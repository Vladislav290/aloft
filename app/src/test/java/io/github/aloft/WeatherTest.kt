package io.github.aloft

import io.github.aloft.data.Alerts
import io.github.aloft.data.ConfidenceLevel
import io.github.aloft.data.ConfidenceMath
import io.github.aloft.data.Hour
import io.github.aloft.data.Imagery
import io.github.aloft.data.Nowcast
import io.github.aloft.data.OpenMeteo
import io.github.aloft.data.Sky
import io.github.aloft.scene.SceneParams
import io.github.aloft.scene.SceneShader
import io.github.aloft.ui.Format
import io.github.aloft.ui.SunMath
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    @Test
    fun wmoCodesMapToSky() {
        assertEquals(Sky.CLEAR, Sky.fromWmo(0))
        assertEquals(Sky.CLOUDY, Sky.fromWmo(3))
        assertEquals(Sky.FOG, Sky.fromWmo(48))
        assertEquals(Sky.HEAVY_RAIN, Sky.fromWmo(82))
        assertEquals(Sky.SNOW, Sky.fromWmo(86))
        assertEquals(Sky.STORM, Sky.fromWmo(99))
        assertTrue(Sky.FREEZING.wet)
    }

    @Test
    fun nowcastFindsStartAndStop() {
        val n = Nowcast(1000, listOf(0.0, 0.0, 0.4, 0.8, 0.0, 0.0))
        assertEquals(30 * 60L - 0, n.rainStartsIn(1000)!!)
        assertNull(n.rainStopsIn(1000))
        // Inside the rainy steps: it stops at the fifth step.
        val during = 1000 + 2 * 900L + 60
        assertEquals(1000 + 4 * 900L - during, n.rainStopsIn(during)!!)
        assertNull(Nowcast(0, listOf(0.0, 0.0)).rainStartsIn(0))
    }

    @Test
    fun confidenceFollowsModelSpread() {
        val agree = ConfidenceMath.from(
            listOf(listOf(5.0, 6.0), listOf(5.2, 6.1), listOf(4.9, 5.8)),
            listOf(listOf(0.0, 0.0), listOf(0.0, 0.0), listOf(0.0, 0.0)),
        )!!
        assertEquals(ConfidenceLevel.HIGH, agree.level)
        assertEquals(3, agree.models)

        val apart = ConfidenceMath.from(
            listOf(listOf(3.0, 3.0), listOf(12.0, 12.0), listOf(9.0, 9.0), listOf(5.0, 5.0)),
            listOf(listOf(0.0, 1.0), listOf(0.0, 0.0), listOf(0.0, 0.0), listOf(0.0, 0.0)),
        )!!
        assertEquals(ConfidenceLevel.LOW, apart.level)

        // One biased model out of four does not make the forecast uncertain.
        val biased = ConfidenceMath.from(
            listOf(listOf(3.3, 5.9), listOf(10.4, 12.3), listOf(5.8, 5.6), listOf(4.8, 5.0)),
            listOf(listOf(0.0, 0.0), listOf(0.0, 0.0), listOf(0.0, 0.0), listOf(0.0, 0.0)),
        )!!
        assertEquals(ConfidenceLevel.HIGH, biased.level)

        // A regional model with no data for the place is ignored.
        val oneModel = ConfidenceMath.from(listOf(listOf(1.0), listOf(null)), listOf(listOf(0.0), listOf(null)))
        assertNull(oneModel)
    }

    @Test
    fun parsesOpenMeteoResponse() {
        val f = OpenMeteo.parse(JSONObject(SAMPLE), JSONObject(ENSEMBLE), 42)
        assertEquals(5.4, f.current.temp, 0.001)
        assertEquals(Sky.CLOUDY, f.current.sky)
        assertEquals(false, f.current.isDay)
        assertEquals(2, f.hours.size)
        assertEquals(2, f.days.size)
        assertEquals(Sky.FOG, f.days[0].sky)
        assertEquals(1797576720L, f.days[0].sunrise)
        assertEquals(4, f.nowcast!!.mm.size)
        assertEquals("Europe/Vienna", f.timezone)
        assertNotNull(f.confidence)
        assertEquals(4, f.confidence!!.models)
    }

    @Test
    fun sceneFollowsSunAndWeather() {
        val f = OpenMeteo.parse(JSONObject(SAMPLE), null, 42)
        val rise = f.days[0].sunrise
        val set = f.days[0].sunset
        fun hour(time: Long, code: Int, mm: Double) = Hour(time, 5.0, code, 80, mm, true)
        fun light(time: Long) = hour(time, 3, 0.0).let { SceneParams.light(f, time, SceneParams.at(f, it)) }
        assertEquals("night", light(rise - 3 * 3600))
        assertEquals("dawn", light(rise + 10 * 60))
        assertEquals("day", light((rise + set) / 2))
        assertEquals("dusk", light(set - 10 * 60))
        assertEquals("night", light(set + 3 * 3600))

        val noon = (rise + set) / 2
        assertTrue(SceneParams.at(f, hour(noon, 65, 5.0)).rain > SceneParams.at(f, hour(noon, 51, 0.2)).rain)
        assertEquals(0f, SceneParams.at(f, hour(noon, 0, 0.0)).rain)
        assertTrue(SceneParams.at(f, hour(noon, 73, 1.0)).snow > 0f)
        assertTrue(SceneParams.at(f, hour(noon, 95, 3.0)).storm)
    }
    @Test
    fun parsesMeteoAlarmForMatchingArea() {
        val json = JSONObject(
            """{"warnings":[{"alert":{"info":[
              {"language":"de-DE","event":"Glatteiswarnung","headline":"Glatteiswarnung","senderName":"GeoSphere Austria",
               "area":[{"areaDesc":"Salzburg Stadt"}],"onset":"2026-12-18T09:00:00+01:00","expires":"2026-12-19T12:00:00+01:00",
               "parameter":[{"valueName":"awareness_level","value":"2; yellow; Moderate"}]},
              {"language":"en-GB","event":"Snow-Icewarning","headline":"Snow-ice warning","senderName":"GeoSphere Austria",
               "area":[{"areaDesc":"Salzburg Stadt"}],"onset":"2026-12-18T09:00:00+01:00","expires":"2026-12-19T12:00:00+01:00",
               "parameter":[{"valueName":"awareness_level","value":"2; yellow; Moderate"}]}]}},
              {"alert":{"info":[{"language":"en-GB","event":"Wind","headline":"Wind","area":[{"areaDesc":"Bregenz"}],
               "expires":"2026-12-19T12:00:00+01:00","parameter":[{"valueName":"awareness_level","value":"3; orange; Severe"}]}]}}]}""",
        )
        val now = 1797600000L
        val alerts = Alerts.parse(json, listOf("Salzburg"), "en", now)
        assertEquals(1, alerts.size)
        assertEquals("Snow-ice warning", alerts[0].headline)
        assertEquals(2, alerts[0].level)
        assertTrue(Alerts.parse(json, listOf("Wien"), "en", now).isEmpty())
        assertEquals("czechia", Alerts.FEEDS["cz"])
    }

    @Test
    fun imageryCoversEuropeWithSharperNationalTiles() {
        val all = listOf("at", "ch", "fr", "nl", "es", "pl").map { Imagery.national(it)!! } + Imagery.EUROPE
        for (i in all) {
            assertTrue(i.url, i.url.startsWith("https://"))
            for (part in listOf("{z}", "{x}", "{y}")) assertTrue(i.url, i.url.contains(part))
            assertTrue(i.credit.isNotBlank())
        }
        assertEquals(Imagery.national("at"), Imagery.national("AT"))
        assertNull(Imagery.national("de"))
        assertNull(Imagery.national(null))
    }

    @Test
    fun sunTravelsByDayAndMoonByNight() {
        val days = OpenMeteo.parse(JSONObject(SAMPLE), null, 42).days
        val d = days[0]
        assertEquals(SunMath.Phase(false, d.sunrise, d.sunset), SunMath.phase(days, (d.sunrise + d.sunset) / 2))
        assertEquals(SunMath.Phase(true, d.sunset, days[1].sunrise), SunMath.phase(days, d.sunset + 60))
        // Past midnight it is still the same night, ending at the new day's sunrise.
        val early = SunMath.phase(days, days[1].time + 3600)!!
        assertTrue(early.night)
        assertEquals(days[1].sunrise, early.to)

        val day = SunMath.phase(days, d.sunrise)!!
        assertEquals(0f, day.progress(d.sunrise), 0.001f)
        assertEquals(0.5f, day.progress((d.sunrise + d.sunset) / 2), 0.001f)
        assertEquals(1f, day.progress(d.sunset + 999), 0.001f)
        // Sunrise 07:52, sunset 16:16 in Salzburg: whole hours from 8 to 16.
        assertEquals((8..16).toList(), SunMath.hours(day, 3600).map { it.second })
    }
    @Test
    fun compassRoundsToNearestPoint() {
        val p = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        assertEquals("N", Format.compass(350, p))
        assertEquals("S", Format.compass(173, p))
        assertEquals("NE", Format.compass(40, p))
        assertEquals("N", Format.compass(-10, p))
    }

    @Test
    fun shaderIsWellFormed() {
        val s = SceneShader.SOURCE
        assertEquals(s.count { it == '{' }, s.count { it == '}' })
        assertEquals(s.count { it == '(' }, s.count { it == ')' })
        assertEquals(1, Regex("half4 main\\(").findAll(s).count())
        for (u in listOf("iResolution", "iTime", "photo", "iPhoto", "iHasPhoto", "iParallax", "iRain", "iSnow", "iFog",
            "iCloud", "iFlash", "iNight", "iGolden", "iScrim")) {
            assertTrue("missing $u", Regex("uniform \\w+ $u;").containsMatchIn(s))
        }
    }

    companion object {
        const val SAMPLE = """{"latitude":47.792366,"longitude":13.05074,"utc_offset_seconds":3600,"timezone":"Europe/Vienna",
"current":{"time":1797615900,"interval":900,"temperature_2m":5.4,"apparent_temperature":2.5,"weather_code":3,"is_day":0,"precipitation":0.00,"wind_speed_10m":6.2,"wind_direction_10m":173,"wind_gusts_10m":12.2,"relative_humidity_2m":72,"surface_pressure":950.9,"cloud_cover":100,"visibility":7120.00,"uv_index":0.00},
"minutely_15":{"time":[1797615900,1797616800,1797617700,1797618600],"precipitation":[0.00,0.00,0.00,0.00]},
"hourly":{"time":[1797613200,1797616800],"temperature_2m":[3.3,5.9],"weather_code":[3,3],"precipitation_probability":[0,0],"precipitation":[0.00,0.00],"is_day":[0,0]},
"daily":{"time":[1797548400,1797634800],"weather_code":[45,48],"temperature_2m_max":[7.1,1.8],"temperature_2m_min":[-2.4,-2.9],"sunrise":[1797576720,1797663159],"sunset":[1797607000,1797693423],"precipitation_probability_max":[0,0],"uv_index_max":[1.25,1.20]}}"""

        const val ENSEMBLE = """{"hourly":{"time":[1797613200,1797616800,1797620400],
"temperature_2m_icon_seamless":[3.3,5.9,5.4],"precipitation_icon_seamless":[0.00,0.00,0.00],
"temperature_2m_meteofrance_seamless":[10.4,12.3,12.3],"precipitation_meteofrance_seamless":[0.00,0.00,0.00],
"temperature_2m_ecmwf_ifs025":[5.8,5.6,5.2],"precipitation_ecmwf_ifs025":[0.00,0.00,0.00],
"temperature_2m_ukmo_seamless":[4.8,5.0,5.3],"precipitation_ukmo_seamless":[0.00,0.00,0.10]}}"""
    }
}
