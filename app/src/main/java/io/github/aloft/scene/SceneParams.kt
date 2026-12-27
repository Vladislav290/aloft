package io.github.aloft.scene

import io.github.aloft.data.Forecast
import io.github.aloft.data.Hour
import io.github.aloft.data.Sky

/** Scenes that can be forced from settings, to see every kind of weather. */
enum class Demo(val sky: Sky?, val day: Boolean?) {
    AUTO(null, null), CLEAR(Sky.CLEAR, true), CLOUDY(Sky.CLOUDY, true), RAIN(Sky.RAIN, true),
    STORM(Sky.STORM, true), SNOW(Sky.SNOW, true), FOG(Sky.FOG, true), SUNSET(Sky.PARTLY, true), NIGHT(Sky.CLEAR, false),
}

/** How much of each effect the scene shader draws, all 0..1. */
data class SceneParams(
    val rain: Float = 0f,
    val snow: Float = 0f,
    val fog: Float = 0f,
    val cloud: Float = 0.2f,
    val storm: Boolean = false,
    val night: Float = 0f,
    val golden: Float = 0f,
) {
    val animated: Boolean get() = rain > 0f || snow > 0f || storm

    companion object {
        fun from(f: Forecast, now: Long, demo: Demo = Demo.AUTO): SceneParams {
            if (demo != Demo.AUTO) return demo(demo)
            val c = f.current
            return of(c.sky, c.precip, c.cloud, c.visibility, sun(f, now))
        }

        /** The scene at a forecast hour, for looking ahead. */
        fun at(f: Forecast, hour: Hour): SceneParams =
            of(hour.sky, hour.precip, if (hour.sky == Sky.CLEAR) 10 else 85, 0.0, sun(f, hour.time))

        /** Light for the 3D view, from the sun at the place itself: dawn, day, dusk or night. */
        fun light(f: Forecast, time: Long, p: SceneParams): String {
            val day = f.days.lastOrNull { it.time <= time } ?: f.days.firstOrNull()
            val noon = day?.let { (it.sunrise + it.sunset) / 2 } ?: time
            return when {
                p.golden > 0.25f || p.night in 0.15f..0.75f -> if (time < noon) "dawn" else "dusk"
                p.night > 0.75f -> "night"
                else -> "day"
            }
        }

        private fun of(sky: Sky, precip: Double, cloudCover: Int, visibility: Double, sun: Pair<Float, Float>): SceneParams {
            val intensity = (precip / 3.0).toFloat().coerceIn(0.25f, 1f)
            val rain = when (sky) {
                Sky.DRIZZLE -> 0.3f
                Sky.RAIN -> maxOf(0.55f, intensity)
                Sky.HEAVY_RAIN -> 1f
                Sky.FREEZING -> 0.5f
                Sky.STORM -> 0.9f
                else -> 0f
            }
            val snow = if (sky == Sky.SNOW) maxOf(0.5f, intensity) else 0f
            val fog = when {
                sky == Sky.FOG -> 0.85f
                visibility in 1.0..3000.0 -> 0.45f
                else -> 0f
            }
            val cloud = when (sky) {
                Sky.CLEAR -> (cloudCover / 100f).coerceAtMost(0.25f)
                Sky.PARTLY -> 0.4f
                else -> maxOf(0.75f, cloudCover / 100f)
            }
            val (night, golden) = sun
            return SceneParams(rain, snow, fog, cloud, sky == Sky.STORM, night, golden)
        }

        /** Night 0..1 and golden hour 0..1 from today's (or tomorrow's) sunrise and sunset. */
        fun sun(f: Forecast, now: Long): Pair<Float, Float> {
            val day = f.days.lastOrNull { it.time <= now } ?: f.days.firstOrNull() ?: return 0f to 0f
            val rise = day.sunrise
            val set = day.sunset
            if (rise == 0L || set == 0L) return (if (f.current.isDay) 0f else 1f) to 0f
            val morning = ramp(now, rise - 40 * 60, rise + 20 * 60)
            val evening = ramp(now, set - 20 * 60, set + 40 * 60)
            val night = when {
                now < (rise + set) / 2 -> 1f - morning
                else -> evening
            }
            val golden = maxOf(
                bump(now, rise - 20 * 60, rise + 75 * 60),
                bump(now, set - 75 * 60, set + 20 * 60),
            ) * (1f - night)
            return night to golden
        }

        private fun ramp(t: Long, a: Long, b: Long): Float = ((t - a).toFloat() / (b - a)).coerceIn(0f, 1f)

        private fun bump(t: Long, a: Long, b: Long): Float {
            if (t <= a || t >= b) return 0f
            val x = (t - a).toFloat() / (b - a)
            return (1f - kotlin.math.abs(x * 2f - 1f)).coerceIn(0f, 1f).let { it * (2f - it) }
        }

        fun demo(d: Demo) = when (d) {
            Demo.AUTO, Demo.CLEAR -> SceneParams(cloud = 0.1f)
            Demo.CLOUDY -> SceneParams(cloud = 0.9f)
            Demo.RAIN -> SceneParams(rain = 0.75f, cloud = 0.9f)
            Demo.STORM -> SceneParams(rain = 1f, cloud = 1f, storm = true, night = 0.35f)
            Demo.SNOW -> SceneParams(snow = 0.8f, cloud = 0.85f)
            Demo.FOG -> SceneParams(fog = 0.85f, cloud = 0.8f)
            Demo.SUNSET -> SceneParams(cloud = 0.3f, golden = 1f)
            Demo.NIGHT -> SceneParams(cloud = 0.15f, night = 1f)
        }
    }
}
