package io.github.aloft.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Open-Meteo picks the best regional model for a place by itself ("best match"): DWD ICON-D2,
 * Météo-France AROME, KNMI and DMI HARMONIE, MeteoSwiss ICON-CH and others across Europe.
 * A second, small request asks several independent models for the next day, to say how sure
 * the forecast is.
 */
object OpenMeteo {
    private const val BASE = "https://api.open-meteo.com/v1/forecast"

    val ENSEMBLE = listOf("icon_seamless", "meteofrance_seamless", "ecmwf_ifs025", "ukmo_seamless")

    fun forecastUrl(lat: Double, lon: Double): String = BASE + "?" + listOf(
        "latitude=${fmt(lat)}",
        "longitude=${fmt(lon)}",
        "current=temperature_2m,apparent_temperature,weather_code,is_day,precipitation,wind_speed_10m," +
            "wind_direction_10m,wind_gusts_10m,relative_humidity_2m,pressure_msl,cloud_cover,visibility,uv_index",
        "minutely_15=precipitation",
        "forecast_minutely_15=12",
        "hourly=temperature_2m,weather_code,precipitation_probability,precipitation,is_day",
        "forecast_hours=48",
        "daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,precipitation_probability_max,uv_index_max",
        "forecast_days=10",
        "timezone=auto",
        "timeformat=unixtime",
    ).joinToString("&")

    fun ensembleUrl(lat: Double, lon: Double): String = BASE + "?" + listOf(
        "latitude=${fmt(lat)}",
        "longitude=${fmt(lon)}",
        "hourly=temperature_2m,precipitation",
        "models=" + ENSEMBLE.joinToString(","),
        "forecast_hours=24",
        "timezone=auto",
        "timeformat=unixtime",
    ).joinToString("&")

    private fun fmt(v: Double) = String.format(Locale.US, "%.3f", v)

    fun parse(main: JSONObject, ensemble: JSONObject?, fetchedAt: Long): Forecast {
        val c = main.getJSONObject("current")
        val current = Current(
            time = c.getLong("time"),
            temp = c.optDouble("temperature_2m", 0.0),
            feels = c.optDouble("apparent_temperature", c.optDouble("temperature_2m", 0.0)),
            code = c.optInt("weather_code", 3),
            isDay = c.optInt("is_day", 1) == 1,
            precip = c.optDouble("precipitation", 0.0),
            wind = c.optDouble("wind_speed_10m", 0.0),
            windDir = c.optInt("wind_direction_10m", 0),
            gusts = c.optDouble("wind_gusts_10m", 0.0),
            humidity = c.optInt("relative_humidity_2m", 0),
            // Reduced to sea level, as weather reports give it.
            pressure = c.optDouble("pressure_msl", c.optDouble("surface_pressure", 0.0)),
            cloud = c.optInt("cloud_cover", 0),
            visibility = c.optDouble("visibility", 0.0),
            uv = c.optDouble("uv_index", 0.0),
        )

        val h = main.getJSONObject("hourly")
        val ht = h.getJSONArray("time")
        val hours = List(ht.length()) { i ->
            Hour(
                time = ht.getLong(i),
                temp = h.getJSONArray("temperature_2m").numAt(i) ?: 0.0,
                code = h.getJSONArray("weather_code").numAt(i)?.toInt() ?: 3,
                pop = h.optJSONArray("precipitation_probability")?.numAt(i)?.toInt() ?: 0,
                precip = h.optJSONArray("precipitation")?.numAt(i) ?: 0.0,
                isDay = (h.optJSONArray("is_day")?.numAt(i) ?: 1.0) > 0.5,
            )
        }

        val d = main.getJSONObject("daily")
        val dt = d.getJSONArray("time")
        val days = List(dt.length()) { i ->
            Day(
                time = dt.getLong(i),
                min = d.getJSONArray("temperature_2m_min").numAt(i) ?: 0.0,
                max = d.getJSONArray("temperature_2m_max").numAt(i) ?: 0.0,
                code = d.getJSONArray("weather_code").numAt(i)?.toInt() ?: 3,
                sunrise = d.getJSONArray("sunrise").numAt(i)?.toLong() ?: 0L,
                sunset = d.getJSONArray("sunset").numAt(i)?.toLong() ?: 0L,
                pop = d.optJSONArray("precipitation_probability_max")?.numAt(i)?.toInt() ?: 0,
                uvMax = d.optJSONArray("uv_index_max")?.numAt(i) ?: 0.0,
            )
        }

        val nowcast = main.optJSONObject("minutely_15")?.let { m ->
            val t = m.getJSONArray("time")
            val p = m.getJSONArray("precipitation")
            if (t.length() == 0) null else Nowcast(t.getLong(0), List(p.length()) { p.numAt(it) ?: 0.0 })
        }

        return Forecast(
            lat = main.getDouble("latitude"),
            lon = main.getDouble("longitude"),
            utcOffset = main.optInt("utc_offset_seconds", 0),
            timezone = main.optString("timezone", "UTC"),
            current = current,
            hours = hours,
            days = days,
            nowcast = nowcast,
            confidence = ensemble?.let(::parseConfidence),
            fetchedAt = fetchedAt,
        )
    }

    fun parseConfidence(json: JSONObject): Confidence? {
        val h = json.optJSONObject("hourly") ?: return null
        val temps = ENSEMBLE.map { m -> h.optJSONArray("temperature_2m_$m")?.toNullableList() ?: emptyList() }
        val precips = ENSEMBLE.map { m -> h.optJSONArray("precipitation_$m")?.toNullableList() ?: emptyList() }
        return ConfidenceMath.from(temps, precips)
    }

    private fun JSONArray.numAt(i: Int): Double? =
        if (i >= length() || isNull(i)) null else optDouble(i).takeUnless { it.isNaN() }

    private fun JSONArray.toNullableList(): List<Double?> = List(length()) { numAt(it) }
}
