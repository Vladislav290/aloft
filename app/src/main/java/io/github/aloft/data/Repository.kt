package io.github.aloft.data

import android.content.Context
import android.location.Location
import io.github.aloft.BuildConfig
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** Everything one screen or widget needs. */
data class Snapshot(val forecast: Forecast, val place: Place?, val alerts: List<Alert>)

sealed interface LoadState {
    data object Idle : LoadState
    data object Loading : LoadState
    data class Failed(val reason: String) : LoadState
}

/**
 * Single source of truth for the app and its widgets. Raw responses are cached on disk; a refresh
 * is skipped while data is fresh and the phone has not moved far, which keeps network and battery
 * use low.
 */
class Repository private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("aloft", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "weather").apply { mkdirs() }
    private val places = Places(context)
    private val locator = Locator(context)
    private val lock = Mutex()

    /** The whole saved forecast (16 days); the screens get a trimmed or offline-built copy. */
    private var raw: Forecast? = null
    private var skill = runCatching { Skill.fromJson(JSONObject(File(dir, "skill.json").readText())) }.getOrDefault(Skill())
    private var normals = runCatching { LocalNormals.fromJson(JSONObject(File(dir, "normals.json").readText())) }.getOrNull()
    private val grid by lazy { runCatching { ClimateGrid(context.assets.open("climate.bin").use { it.readBytes() }) }.getOrNull() }

    private val _snapshot = MutableStateFlow(loadCached())
    val snapshot: StateFlow<Snapshot?> = _snapshot.asStateFlow()

    private val _state = MutableStateFlow<LoadState>(LoadState.Idle)
    val state: StateFlow<LoadState> = _state.asStateFlow()

    var mapboxToken: String
        get() = prefs.getString("mapbox_token", null)?.takeIf { it.isNotBlank() } ?: io.github.aloft.Updates.kept(context, "mapbox", BuildConfig.MAPBOX_TOKEN)
        set(v) = prefs.edit().putString("mapbox_token", v.trim()).apply()

    var rainAlerts: Boolean
        get() = prefs.getBoolean("rain_alerts", false)
        set(v) = prefs.edit().putBoolean("rain_alerts", v).apply()

    private val _look = MutableStateFlow(
        Look(
            theme = runCatching { ThemeMode.valueOf(prefs.getString("theme", "")!!) }.getOrDefault(ThemeMode.SYSTEM),
            fps = prefs.getInt("fps", 60).takeIf { it in Look.FPS } ?: 60,
            haptics = prefs.getBoolean("haptics", true),
        ),
    )
    val look: StateFlow<Look> = _look.asStateFlow()

    fun setLook(look: Look) {
        _look.value = look
        prefs.edit().putString("theme", look.theme.name).putInt("fps", look.fps).putBoolean("haptics", look.haptics).apply()
    }

    val hasLocation: Boolean get() = prefs.contains("lat")

    /** The exact point in use; the forecast's own coordinates are snapped to the model grid. */
    val position: Pair<Double, Double>?
        get() = if (hasLocation) prefs.getFloat("lat", 0f).toDouble() to prefs.getFloat("lon", 0f).toDouble() else null

    /** True when the user picked a city, so the device location is not used. */
    val manual: Boolean get() = prefs.getBoolean("manual", false)

    /** Shows the weather for a chosen city until [useDeviceLocation] is called. */
    suspend fun choose(city: City): Snapshot? {
        prefs.edit().putFloat("lat", city.lat.toFloat()).putFloat("lon", city.lon.toFloat())
            .putBoolean("manual", true).apply()
        return refresh(locate = false, force = true)
    }

    suspend fun useDeviceLocation(): Snapshot? {
        prefs.edit().putBoolean("manual", false).apply()
        return refresh(locate = true, force = true)
    }

    /**
     * @param locate take a new location fix (only from the foreground; ignored for a chosen city).
     * @param force refresh even if the cached forecast is fresh.
     */
    suspend fun refresh(locate: Boolean, force: Boolean = false): Snapshot? = lock.withLock {
        _state.value = LoadState.Loading
        try {
            var lat = prefs.getFloat("lat", Float.NaN).toDouble()
            var lon = prefs.getFloat("lon", Float.NaN).toDouble()
            var moved = false
            if (locate && !manual) {
                val loc = locator.fix()
                if (loc != null) {
                    if (lat.isNaN() || distanceKm(lat, lon, loc.latitude, loc.longitude) > MOVE_KM) moved = true
                    lat = loc.latitude
                    lon = loc.longitude
                    prefs.edit().putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat()).apply()
                } else if (lat.isNaN()) {
                    _state.value = LoadState.Failed(if (locator.enabled()) REASON_NO_FIX else REASON_LOCATION_OFF)
                    return@withLock null
                }
            }
            if (lat.isNaN()) {
                _state.value = LoadState.Failed(REASON_NO_FIX)
                return@withLock null
            }

            val current = _snapshot.value
            val age = System.currentTimeMillis() / 1000 - (current?.forecast?.fetchedAt ?: 0)
            // Place names and warnings come in the app's language, so a switch needs a new fetch.
            val language = Locale.getDefault().language
            val sameLanguage = prefs.getString("language", null) == language
            if (!force && !moved && sameLanguage && current?.place != null && age < FRESH_S) {
                _state.value = LoadState.Idle
                return@withLock current
            }

            val result = coroutineScope {
                val main = async { Http.text(OpenMeteo.forecastUrl(lat, lon)) }
                val norm = async {
                    val have = normals
                    if (have != null && distanceKm(have.lat, have.lon, lat, lon) < NORMALS_KM) null
                    else runCatching { LocalNormals.fromArchive(JSONObject(Http.text(LocalNormals.archiveUrl(lat, lon)))) }.getOrNull()
                }
                val ensemble = async { runCatching { Http.text(OpenMeteo.ensembleUrl(lat, lon)) }.getOrNull() }
                val place = async { runCatching { places.lookup(lat, lon) }.getOrNull() }

                val mainText = main.await()
                val ensText = ensemble.await()
                val now = System.currentTimeMillis() / 1000
                val full = OpenMeteo.parse(JSONObject(mainText), ensText?.let(::JSONObject), now)
                learnFrom(full)
                raw = full
                norm.await()?.let { n -> normals = n; File(dir, "normals.json").writeText(n.toJson().toString()) }
                val forecast = Offline.trim(full, now)
                File(dir, "main.json").writeText(mainText)
                ensText?.let { File(dir, "ensemble.json").writeText(it) }
                File(dir, "meta.json").writeText(JSONObject().put("fetchedAt", now).toString())

                val p = place.await() ?: current?.place
                val alerts = p?.let { runCatching { fetchAlerts(it, now) }.getOrNull() } ?: current?.alerts.orEmpty()
                File(dir, "alerts.json").writeText(alertsToJson(alerts).toString())
                Snapshot(forecast, p, alerts)
            }
            _snapshot.value = result
            prefs.edit().putString("language", language).apply()
            _state.value = LoadState.Idle
            result
        } catch (e: kotlinx.coroutines.CancellationException) {
            _state.value = LoadState.Idle
            throw e
        } catch (e: Exception) {
            // No network (or the service is down): work the forecast out on the phone instead.
            val built = offlineSnapshot(System.currentTimeMillis() / 1000)
            if (built != null) {
                _snapshot.value = built
                _state.value = LoadState.Idle
            } else {
                _state.value = LoadState.Failed(e.message ?: e.javaClass.simpleName)
            }
            _snapshot.value
        }
    }

    /** Compares what the last saved forecast said for this moment with what the models see now. */
    private fun learnFrom(fresh: Forecast) {
        val old = raw ?: return
        if (distanceKm(old.lat, old.lon, fresh.lat, fresh.lon) > NORMALS_KM) return
        val t = fresh.current.time
        val list = old.hours
        val i = list.indexOfFirst { it.time > t }
        if (i <= 0) return
        val a = list[i - 1]; val b = list[i]
        val predicted = a.temp + (b.temp - a.temp) * (t - a.time).toDouble() / (b.time - a.time)
        skill.learn(t - old.fetchedAt, predicted, fresh.current.temp)
        runCatching { File(dir, "skill.json").writeText(skill.toJson().toString()) }
    }

    /** A forecast built without network from the saved one, the normals and what was learned; null if the place is unknown. */
    fun offlineSnapshot(now: Long): Snapshot? {
        val lat = prefs.getFloat("lat", Float.NaN).toDouble().takeUnless { it.isNaN() } ?: raw?.lat ?: return null
        val lon = prefs.getFloat("lon", Float.NaN).toDouble().takeUnless { it.isNaN() } ?: raw?.lon ?: return null
        val saved = raw?.takeIf { distanceKm(it.lat, it.lon, lat, lon) < NORMALS_KM && now - it.fetchedAt < 16 * 86_400 }
        val local = normals?.takeIf { distanceKm(it.lat, it.lon, lat, lon) < NORMALS_KM }
        val forecast = Offline.build(Offline.Inputs(lat, lon, saved, local, grid, skill), now)
        val prev = _snapshot.value
        val place = prev?.place ?: places.cachedOnly(lat, lon)
        return Snapshot(forecast, place, prev?.alerts.orEmpty().filter { it.expires > now })
    }

    private suspend fun fetchAlerts(place: Place, now: Long): List<Alert> {
        val url = Alerts.feedUrl(place.countryCode) ?: return emptyList()
        val json = JSONObject(Http.text(url))
        return Alerts.parse(json, place.areas, Locale.getDefault().language, now)
    }

    private fun loadCached(): Snapshot? = runCatching {
        val main = File(dir, "main.json").takeIf(File::exists) ?: return null
        val ens = File(dir, "ensemble.json").takeIf(File::exists)?.readText()?.let(::JSONObject)
        val fetchedAt = JSONObject(File(dir, "meta.json").readText()).getLong("fetchedAt")
        val full = OpenMeteo.parse(JSONObject(main.readText()), ens, fetchedAt)
        raw = full
        val now = System.currentTimeMillis() / 1000
        // An old forecast is not shown as it was: hours have passed, so it is worked out again for now.
        val forecast = if (now - fetchedAt > STALE_S) Offline.build(Offline.Inputs(full.lat, full.lon, full, normals, grid, skill), now) else Offline.trim(full, now)
        val lat = prefs.getFloat("lat", Float.NaN).toDouble()
        val lon = prefs.getFloat("lon", Float.NaN).toDouble()
        val place = if (lat.isNaN()) null else places.cachedOnly(lat, lon)
        val alerts = File(dir, "alerts.json").takeIf(File::exists)?.readText()?.let { alertsFromJson(JSONArray(it)) }
            .orEmpty().filter { it.expires > System.currentTimeMillis() / 1000 }
        Snapshot(forecast, place, alerts)
    }.getOrNull()

    private fun alertsToJson(list: List<Alert>) = JSONArray().apply {
        list.forEach {
            put(
                JSONObject().put("event", it.event).put("headline", it.headline).put("description", it.description)
                    .put("level", it.level).put("onset", it.onset).put("expires", it.expires).put("sender", it.sender),
            )
        }
    }

    private fun alertsFromJson(a: JSONArray) = List(a.length()) { i ->
        val o = a.getJSONObject(i)
        Alert(
            o.getString("event"), o.getString("headline"), o.optString("description"), o.getInt("level"),
            o.getLong("onset"), o.getLong("expires"), o.optString("sender"),
        )
    }

    companion object {
        const val REASON_LOCATION_OFF = "location_off"
        const val REASON_NO_FIX = "no_fix"
        const val FRESH_S = 20 * 60
        const val MOVE_KM = 3.0
        const val STALE_S = 45 * 60
        const val NORMALS_KM = 25.0

        @Volatile private var instance: Repository? = null

        fun get(context: Context): Repository =
            instance ?: synchronized(this) {
                instance ?: Repository(context.applicationContext).also { instance = it }
            }

        fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val out = FloatArray(1)
            Location.distanceBetween(lat1, lon1, lat2, lon2, out)
            return out[0] / 1000.0
        }
    }
}
