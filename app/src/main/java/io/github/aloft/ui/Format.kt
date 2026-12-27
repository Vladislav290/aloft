package io.github.aloft.ui

import io.github.aloft.R
import io.github.aloft.data.Sky
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

object Format {
    fun temp(v: Double): String = "${v.roundToInt()}°".replace('-', '\u2212')

    fun zone(id: String): ZoneId = runCatching { ZoneId.of(id) }.getOrDefault(ZoneId.systemDefault())

    fun hour(epoch: Long, zone: ZoneId): String =
        DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochSecond(epoch).atZone(zone))

    fun hourShort(epoch: Long, zone: ZoneId): String =
        DateTimeFormatter.ofPattern("HH").format(Instant.ofEpochSecond(epoch).atZone(zone))

    fun weekday(epoch: Long, zone: ZoneId): String =
        Instant.ofEpochSecond(epoch).atZone(zone).dayOfWeek
            .getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault())
            .replaceFirstChar { it.titlecase(Locale.getDefault()) }

    /** The nearest of 8 compass points, e.g. "СЗ" or "NW"; [points] starts at north, clockwise. */
    fun compass(deg: Int, points: Array<String>): String =
        points[(((deg % 360 + 360) % 360 + 22.5) / 45.0).toInt() % 8]

    fun skyLabel(sky: Sky): Int = when (sky) {
        Sky.CLEAR -> R.string.sky_clear
        Sky.PARTLY -> R.string.sky_partly
        Sky.CLOUDY -> R.string.sky_cloudy
        Sky.FOG -> R.string.sky_fog
        Sky.DRIZZLE -> R.string.sky_drizzle
        Sky.RAIN -> R.string.sky_rain
        Sky.HEAVY_RAIN -> R.string.sky_heavy_rain
        Sky.FREEZING -> R.string.sky_freezing
        Sky.SNOW -> R.string.sky_snow
        Sky.STORM -> R.string.sky_storm
    }
}
