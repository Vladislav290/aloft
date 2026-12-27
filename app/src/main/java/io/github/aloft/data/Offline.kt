package io.github.aloft.data

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

/** Where a forecast came from. */
enum class Source {
    /** Fresh from the models. */
    LIVE,

    /** Worked out on the phone from the last forecast it saved, corrected by what it learned. */
    SAVED,

    /** Worked out on the phone from climate normals alone: no forecast was ever saved for this place. */
    CLIMATE,
}

/** Typical weather for one day of the year. [wet] is the share of days with at least 1 mm. */
data class Normal(val max: Double, val min: Double, val mm: Double, val wet: Double)

/** Normals for every day of the year at one place, worked out from ten years of past weather. */
class LocalNormals(val lat: Double, val lon: Double, private val max: DoubleArray, private val min: DoubleArray, private val mm: DoubleArray, private val wet: DoubleArray) {
    fun at(doy: Int): Normal { val i = (doy - 1).coerceIn(0, 365); return Normal(max[i], min[i], mm[i], wet[i]) }

    fun toJson(): JSONObject = JSONObject().put("lat", lat).put("lon", lon)
        .put("max", JSONArray(max.map { round1(it) })).put("min", JSONArray(min.map { round1(it) }))
        .put("mm", JSONArray(mm.map { round1(it) })).put("wet", JSONArray(wet.map { (it * 100).roundToInt() / 100.0 }))

    companion object {
        private fun round1(v: Double) = (v * 10).roundToLong() / 10.0

        fun archiveUrl(lat: Double, lon: Double) = "https://archive-api.open-meteo.com/v1/archive?latitude=" + "%.3f".format(java.util.Locale.US, lat) +
            "&longitude=" + "%.3f".format(java.util.Locale.US, lon) + "&start_date=2015-01-01&end_date=2024-12-31" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_sum&timezone=GMT"

        /** Averages each day of the year over all years, then smooths over three weeks so one odd year does not show. */
        fun fromArchive(json: JSONObject): LocalNormals {
            val d = json.getJSONObject("daily")
            val time = d.getJSONArray("time")
            val sums = Array(4) { DoubleArray(366) }
            val count = IntArray(366)
            for (i in 0 until time.length()) {
                val date = java.time.LocalDate.parse(time.getString(i))
                val doy = (if (date.isLeapYear || date.dayOfYear < 60) date.dayOfYear else date.dayOfYear + 1) - 1
                val hi = d.getJSONArray("temperature_2m_max").optDouble(i); val lo = d.getJSONArray("temperature_2m_min").optDouble(i); val p = d.getJSONArray("precipitation_sum").optDouble(i)
                if (hi.isNaN() || lo.isNaN()) continue
                sums[0][doy] += hi; sums[1][doy] += lo; sums[2][doy] += if (p.isNaN()) 0.0 else p; sums[3][doy] += if (!p.isNaN() && p >= 1.0) 1.0 else 0.0
                count[doy]++
            }
            val smooth = Array(4) { k ->
                DoubleArray(366) { day ->
                    var s = 0.0; var n = 0
                    for (o in -10..10) { val j = (day + o + 366) % 366; s += sums[k][j]; n += count[j] }
                    if (n == 0) 0.0 else s / n
                }
            }
            return LocalNormals(json.getDouble("latitude"), json.getDouble("longitude"), smooth[0], smooth[1], smooth[2], smooth[3])
        }

        fun fromJson(o: JSONObject): LocalNormals {
            fun arr(k: String) = o.getJSONArray(k).let { a -> DoubleArray(a.length()) { a.getDouble(it) } }
            return LocalNormals(o.getDouble("lat"), o.getDouble("lon"), arr("max"), arr("min"), arr("mm"), arr("wet"))
        }
    }
}

/**
 * Monthly normals for Europe on a one-degree grid (NASA POWER, MERRA-2), shipped with the app so even
 * a first launch with no network shows a believable week.
 */
class ClimateGrid(bytes: ByteArray) {
    private val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private val lat0: Int; private val lon0: Int; private val nLat: Int; private val nLon: Int

    init {
        require(String(bytes, 0, 4) == "ACL1")
        b.position(4); lat0 = b.short.toInt(); lon0 = b.short.toInt(); nLat = b.short.toInt(); nLon = b.short.toInt()
    }

    fun covers(lat: Double, lon: Double) = lat >= lat0 && lat <= lat0 + nLat - 1 && lon >= lon0 && lon <= lon0 + nLon - 1

    private fun cell(i: Int, j: Int, k: Int): Double {
        val ii = i.coerceIn(0, nLat - 1); val jj = j.coerceIn(0, nLon - 1)
        return b.getShort(12 + ((ii * nLon + jj) * 36 + k) * 2) / 10.0
    }

    /** Bilinear in space, linear between mid-month values in time. */
    fun at(lat: Double, lon: Double, doy: Int): Normal {
        val y = lat - lat0; val x = lon - lon0
        val i = floor(y).toInt(); val j = floor(x).toInt(); val fy = y - i; val fx = x - j
        val m = (doy - 15.5) / 30.44
        val m0 = ((floor(m).toInt() % 12) + 12) % 12; val m1 = (m0 + 1) % 12; val fm = m - floor(m)
        fun v(k: Int): Double {
            fun s(mm: Int) = cell(i, j, k + mm) * (1 - fx) * (1 - fy) + cell(i, j + 1, k + mm) * fx * (1 - fy) + cell(i + 1, j, k + mm) * (1 - fx) * fy + cell(i + 1, j + 1, k + mm) * fx * fy
            return s(m0) * (1 - fm) + s(m1) * fm
        }
        val mm = v(24).coerceAtLeast(0.0)
        return Normal(v(0), v(12), mm, 1 - exp(-mm / 2.6))
    }
}

/** What the phone has learned about the forecasts it got: how far off they were, by how far ahead they looked. */
class Skill(val bias: DoubleArray = DoubleArray(16), val count: IntArray = IntArray(16)) {
    val total get() = count.sum()

    fun of(leadS: Long): Double { val k = (leadS / 86_400).toInt().coerceIn(0, 15); return if (count[k] == 0) 0.0 else bias[k] }

    /** [predicted] minus what came true, [leadS] seconds after the prediction was made. */
    fun learn(leadS: Long, predicted: Double, actual: Double) {
        if (leadS < 3_600) return
        val k = (leadS / 86_400).toInt().coerceIn(0, 15)
        val err = (predicted - actual).coerceIn(-8.0, 8.0)
        bias[k] = if (count[k] == 0) err * 0.5 else bias[k] * 0.75 + err * 0.25
        count[k]++
    }

    fun toJson(): JSONObject = JSONObject().put("bias", JSONArray(bias.map { (it * 100).roundToInt() / 100.0 })).put("count", JSONArray(count.toList()))

    companion object {
        fun fromJson(o: JSONObject?): Skill {
            if (o == null) return Skill()
            val b = o.optJSONArray("bias"); val c = o.optJSONArray("count")
            return Skill(DoubleArray(16) { b?.optDouble(it, 0.0) ?: 0.0 }, IntArray(16) { c?.optInt(it, 0) ?: 0 })
        }
    }
}

/** Sunrise and sunset from the date and place alone (NOAA formulas), good to a minute or two. */
object Sun {
    /** Unix seconds of sunrise and sunset for the UTC calendar day that contains [dayUtc]; null in polar day or night. */
    fun riseSet(dayUtc: Long, lat: Double, lon: Double): Pair<Long, Long>? {
        val jd = Math.floorDiv(dayUtc, 86_400L) * 1.0 + 2440587.5
        val n = kotlin.math.ceil(jd - 2451545.0 + 0.0008)
        val jStar = n - lon / 360.0
        val m = Math.toRadians((357.5291 + 0.98560028 * jStar) % 360)
        val c = 1.9148 * sin(m) + 0.02 * sin(2 * m) + 0.0003 * sin(3 * m)
        val lambda = Math.toRadians((Math.toDegrees(m) + c + 180 + 102.9372) % 360)
        val transit = 2451545.0 + jStar + 0.0053 * sin(m) - 0.0069 * sin(2 * lambda)
        val decl = asin(sin(lambda) * sin(Math.toRadians(23.44)))
        val phi = Math.toRadians(lat)
        val cosW = (sin(Math.toRadians(-0.833)) - sin(phi) * sin(decl)) / (kotlin.math.cos(phi) * kotlin.math.cos(decl))
        if (cosW < -1 || cosW > 1) return null
        val w = Math.toDegrees(acos(cosW)) / 360.0
        fun unix(j: Double) = ((j - 2440587.5) * 86_400).roundToLong()
        return unix(transit - w) to unix(transit + w)
    }

    fun isDay(t: Long, lat: Double, lon: Double): Boolean {
        val rs = riseSet(t - Math.floorMod(t, 86_400L), lat, lon) ?: return abs(lat) < 66 || (lat > 0) == (monthOf(t) in 4..9)
        return t in rs.first..rs.second
    }

    private fun monthOf(t: Long) = java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneOffset.UTC).monthValue
}

/**
 * Builds a whole forecast on the phone when there is no network. The saved forecast is followed for as
 * long as it reaches, corrected by the error the phone has measured; past its end the weather eases
 * from the last forecast day's departure towards the normal for the date.
 */
object Offline {
    private const val H = 3_600L

    class Inputs(val lat: Double, val lon: Double, val saved: Forecast?, val local: LocalNormals?, val grid: ClimateGrid?, val skill: Skill)

    fun normal(i: Inputs, t: Long): Normal {
        val date = java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneOffset.ofTotalSeconds(offset(i))).toLocalDate()
        val doy = if (date.isLeapYear || date.dayOfYear < 60) date.dayOfYear else date.dayOfYear + 1
        i.local?.let { return it.at(doy) }
        i.grid?.takeIf { it.covers(i.lat, i.lon) }?.let { return it.at(i.lat, i.lon, doy) }
        // Far outside the grid: a rough rule from latitude, so something still shows.
        val season = -cos(2 * PI * (doy - 15) / 365.25) * (if (i.lat >= 0) 1 else -1)
        val mean = 27 - 0.42 * abs(i.lat) + season * (0.18 * abs(i.lat))
        return Normal(mean + 5, mean - 5, 2.0, 0.35)
    }

    fun offset(i: Inputs) = i.saved?.utcOffset ?: ((i.lon / 15).roundToInt() * 3600)

    /** The saved forecast's departure from normal at its last day, fading with a four-day e-folding time. */
    private fun anomaly(i: Inputs, t: Long): Double {
        val s = i.saved ?: return 0.0
        val last = s.days.lastOrNull() ?: return 0.0
        val n = normal(i, last.time + 12 * H)
        val a = (last.max + last.min) / 2 - (n.max + n.min) / 2
        val after = ((t - last.time) / 86_400.0 - 1).coerceAtLeast(0.0)
        return a * exp(-after / 4.0)
    }

    private fun lead(i: Inputs, t: Long) = t - (i.saved?.fetchedAt ?: t)

    /** Temperature at [t] from normals, with the day's curve: lowest about sunrise, highest mid-afternoon. */
    private fun climateTemp(i: Inputs, t: Long): Double {
        val off = offset(i)
        val local = Math.floorMod(t + off, 86_400L) / 3600.0
        val dayStart = t - Math.floorMod(t + off, 86_400L)
        val rs = Sun.riseSet(dayStart - off + 12 * H, i.lat, i.lon)
        val rise = rs?.let { Math.floorMod(it.first + off, 86_400L) / 3600.0 } ?: 6.0
        val today = normal(i, t); val a = anomaly(i, t)
        val yesterday = normal(i, t - 86_400); val tomorrow = normal(i, t + 86_400)
        val peak = 15.0
        return a + when {
            local < rise -> { val f = (local + 24 - peak) / (rise + 24 - peak); yesterday.max + (today.min - yesterday.max) * (1 - cos(PI * f)) / 2 }
            local <= peak -> { val f = (local - rise) / (peak - rise); today.min + (today.max - today.min) * (1 - cos(PI * f)) / 2 }
            else -> { val f = (local - peak) / (rise + 24 - peak); today.max + (tomorrow.min - today.max) * (1 - cos(PI * f)) / 2 }
        }
    }

    private fun codeFor(pop: Int, cold: Boolean) = when {
        pop >= 60 -> if (cold) 73 else 61
        pop >= 42 -> 3
        pop >= 25 -> 2
        else -> 1
    }

    private fun savedHour(s: Forecast?, t: Long): Hour? = s?.hours?.let { list ->
        val i = list.indexOfFirst { it.time > t }
        when {
            i <= 0 -> if (list.isNotEmpty() && list.last().time == t) list.last() else null
            else -> { val a = list[i - 1]; val b = list[i]; val f = (t - a.time).toDouble() / (b.time - a.time); a.copy(time = t, temp = a.temp + (b.temp - a.temp) * f) }
        }
    }

    fun hour(i: Inputs, t: Long): Hour {
        savedHour(i.saved, t)?.let { h -> return h.copy(temp = h.temp - i.skill.of(lead(i, t))) }
        val n = normal(i, t)
        val pop = (n.wet * 100).roundToInt()
        val temp = climateTemp(i, t)
        return Hour(t, temp, codeFor(pop, temp < 1), pop, n.mm / 24, Sun.isDay(t, i.lat, i.lon))
    }

    fun day(i: Inputs, start: Long): Day {
        i.saved?.days?.firstOrNull { it.time == start }?.let { d ->
            val b = i.skill.of(lead(i, start + 12 * H))
            return d.copy(min = d.min - b, max = d.max - b)
        }
        val n = normal(i, start + 12 * H); val a = anomaly(i, start + 12 * H)
        val rs = Sun.riseSet(start + 12 * H, i.lat, i.lon) ?: (start + 6 * H to start + 18 * H)
        val pop = (n.wet * 100).roundToInt()
        val uv = (8.5 * sin(Math.toRadians((90 - abs(i.lat) + 23.44 * sin(2 * PI * (dayOfYear(start) - 81) / 365.25)).coerceIn(5.0, 90.0)))).coerceAtLeast(0.5)
        return Day(start, n.min + a, n.max + a, codeFor(pop, n.max + a < 1), rs.first, rs.second, pop, (uv * 10).roundToInt() / 10.0)
    }

    private fun dayOfYear(t: Long) = java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneOffset.UTC).dayOfYear

    /** A full forecast for [now]: 48 hours and 10 days, the current conditions in between. */
    fun build(i: Inputs, now: Long): Forecast {
        val off = offset(i)
        val hourStart = now - Math.floorMod(now, H)
        val hours = List(48) { hour(i, hourStart + it * H) }
        val midnight = now - Math.floorMod(now + off, 86_400L)
        val days = List(10) { day(i, midnight + it * 86_400L) }
        val here = hour(i, now)
        val s = i.saved
        // Wind, humidity and the like cannot be worked out offline: they are kept from the saved
        // conditions while recent, and set to quiet, typical values after that.
        val recent = s != null && now - s.current.time < 6 * H
        val day = Sun.isDay(now, i.lat, i.lon)
        val uvNow = if (!day) 0.0 else (days.first().uvMax * 0.6)
        val current = Current(
            time = now, temp = here.temp,
            feels = if (recent) here.temp + (s!!.current.feels - s.current.temp) else here.temp - if (here.temp < 10) 1.5 else 0.0,
            code = here.code, isDay = day, precip = here.precip,
            wind = if (recent) s!!.current.wind else 9.0, windDir = s?.current?.windDir ?: 240, gusts = if (recent) s!!.current.gusts else 18.0,
            humidity = if (recent) s!!.current.humidity else 72, pressure = if (recent) s!!.current.pressure else 1015.0,
            cloud = when (here.sky) { Sky.CLEAR -> 10; Sky.PARTLY -> 45; else -> 85 }, visibility = if (recent) s!!.current.visibility else 20_000.0, uv = uvNow,
        )
        val nowcast = s?.nowcast?.takeIf { now < it.start + it.mm.size * it.step }
        return Forecast(
            lat = i.lat, lon = i.lon, utcOffset = off, timezone = s?.timezone ?: "UTC", current = current, hours = hours, days = days,
            nowcast = nowcast, confidence = null, fetchedAt = s?.fetchedAt ?: 0L,
            source = if (s != null) Source.SAVED else Source.CLIMATE, learned = i.skill.total,
        )
    }

    /** The live forecast as the screens want it: 48 hours from now and 10 days. */
    fun trim(f: Forecast, now: Long): Forecast {
        val midnight = now - Math.floorMod(now + f.utcOffset, 86_400L)
        return f.copy(hours = f.hours.filter { it.time + H > now }.take(48), days = f.days.filter { it.time >= midnight }.take(10).ifEmpty { f.days.take(10) })
    }
}
