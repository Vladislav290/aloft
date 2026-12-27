package io.github.aloft.data

import kotlin.math.sqrt

/** What the sky is doing, reduced from WMO weather codes to what the scene can draw. */
enum class Sky {
    CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, HEAVY_RAIN, FREEZING, SNOW, STORM;

    val wet: Boolean get() = this == DRIZZLE || this == RAIN || this == HEAVY_RAIN || this == FREEZING || this == STORM

    companion object {
        fun fromWmo(code: Int): Sky = when (code) {
            0, 1 -> CLEAR
            2 -> PARTLY
            3 -> CLOUDY
            45, 48 -> FOG
            51, 53, 55 -> DRIZZLE
            56, 57, 66, 67 -> FREEZING
            61, 63, 80, 81 -> RAIN
            65, 82 -> HEAVY_RAIN
            71, 73, 75, 77, 85, 86 -> SNOW
            95, 96, 99 -> STORM
            else -> CLOUDY
        }
    }
}

data class Current(
    val time: Long,
    val temp: Double,
    val feels: Double,
    val code: Int,
    val isDay: Boolean,
    val precip: Double,
    val wind: Double,
    val windDir: Int,
    val gusts: Double,
    val humidity: Int,
    val pressure: Double,
    val cloud: Int,
    val visibility: Double,
    val uv: Double,
) {
    val sky: Sky get() = Sky.fromWmo(code)
}

data class Hour(val time: Long, val temp: Double, val code: Int, val pop: Int, val precip: Double, val isDay: Boolean) {
    val sky: Sky get() = Sky.fromWmo(code)
}

data class Day(
    val time: Long,
    val min: Double,
    val max: Double,
    val code: Int,
    val sunrise: Long,
    val sunset: Long,
    val pop: Int,
    val uvMax: Double,
) {
    val sky: Sky get() = Sky.fromWmo(code)
}

/** Precipitation in 15-minute steps, starting at [start]. */
data class Nowcast(val start: Long, val mm: List<Double>) {
    val step: Long get() = 15 * 60

    /** Seconds from [now] until rain of at least [threshold] mm per step starts, or null if none ahead. */
    fun rainStartsIn(now: Long, threshold: Double = 0.1): Long? {
        mm.forEachIndexed { i, v ->
            val t = start + i * step
            if (t + step > now && v >= threshold) return (t - now).coerceAtLeast(0)
        }
        return null
    }

    /** Seconds from [now] until a rain spell that is going on now stops, or null if it is dry now. */
    fun rainStopsIn(now: Long, threshold: Double = 0.1): Long? {
        var raining = false
        mm.forEachIndexed { i, v ->
            val t = start + i * step
            if (t + step <= now) return@forEachIndexed
            if (v >= threshold) raining = true
            else if (raining) return (t - now).coerceAtLeast(0)
            else return null
        }
        return null
    }

    val total: Double get() = mm.sum()
}

enum class ConfidenceLevel { HIGH, MEDIUM, LOW }

/** How well independent forecast models agree over the next day. */
data class Confidence(val level: ConfidenceLevel, val tempSpread: Double, val models: Int)

data class Alert(
    val event: String,
    val headline: String,
    val description: String,
    /** MeteoAlarm awareness level: 2 yellow, 3 orange, 4 red. */
    val level: Int,
    val onset: Long,
    val expires: Long,
    val sender: String,
)

data class Forecast(
    val lat: Double,
    val lon: Double,
    val utcOffset: Int,
    val timezone: String,
    val current: Current,
    val hours: List<Hour>,
    val days: List<Day>,
    val nowcast: Nowcast?,
    val confidence: Confidence?,
    val fetchedAt: Long,
    /** Fresh from the models, or worked out on the phone without network. */
    val source: Source = Source.LIVE,
    /** How many past forecasts the offline correction has learned from. */
    val learned: Int = 0,
) {
    val today: Day? get() = days.firstOrNull()

    /** Hours from the current one onward. */
    fun upcoming(now: Long, count: Int = 24): List<Hour> =
        hours.filter { it.time + 3600 > now }.take(count)
}

object ConfidenceMath {
    /**
     * Averages, over every hour, the standard deviation of temperature across models, and how often
     * models disagree on whether it rains. Models with no data for a place (regional ones) are skipped.
     */
    fun from(temps: List<List<Double?>>, precips: List<List<Double?>>): Confidence? {
        val hours = temps.maxOfOrNull { it.size } ?: return null
        var sdSum = 0.0
        var sdCount = 0
        var disagree = 0
        var rainHours = 0
        var modelCount = 0
        for (m in temps.indices) if (temps[m].any { it != null }) modelCount++
        if (modelCount < 2) return null
        for (h in 0 until hours) {
            val t = temps.mapNotNull { it.getOrNull(h) }
            if (t.size >= 2) {
                sdSum += stdDev(withoutOutlier(t))
                sdCount++
            }
            val p = precips.mapNotNull { it.getOrNull(h) }
            if (p.size >= 2) {
                val wet = p.count { it >= 0.1 }
                if (wet > 0) {
                    rainHours++
                    if (wet < p.size) disagree++
                }
            }
        }
        if (sdCount == 0) return null
        val sd = sdSum / sdCount
        val rainSplit = if (rainHours == 0) 0.0 else disagree.toDouble() / rainHours
        val level = when {
            sd < 1.0 && rainSplit < 0.34 -> ConfidenceLevel.HIGH
            // Models often split on a trace of drizzle; on its own that is not an uncertain forecast.
            sd < 2.0 -> ConfidenceLevel.MEDIUM
            else -> ConfidenceLevel.LOW
        }
        return Confidence(level, sd, modelCount)
    }

    /**
     * With four or more models, leaves out the one farthest from the median: a single coarse model
     * is often several degrees off in mountains, and that alone should not read as "uncertain".
     */
    fun withoutOutlier(v: List<Double>): List<Double> {
        if (v.size < 4) return v
        val s = v.sorted()
        val median = (s[(s.size - 1) / 2] + s[s.size / 2]) / 2
        return v - v.maxBy { kotlin.math.abs(it - median) }
    }

    fun stdDev(v: List<Double>): Double {
        val mean = v.average()
        return sqrt(v.sumOf { (it - mean) * (it - mean) } / v.size)
    }
}
