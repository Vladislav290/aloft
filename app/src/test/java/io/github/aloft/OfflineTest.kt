package io.github.aloft

import io.github.aloft.data.ClimateGrid
import io.github.aloft.data.Current
import io.github.aloft.data.Day
import io.github.aloft.data.Forecast
import io.github.aloft.data.Hour
import io.github.aloft.data.Offline
import io.github.aloft.data.Skill
import io.github.aloft.data.Source
import io.github.aloft.data.Sun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneOffset
import java.time.ZonedDateTime

class OfflineTest {
    private val grid = ClimateGrid(File("src/main/assets/climate.bin").readBytes())
    private val salzburg = 47.80 to 13.04

    private fun t(y: Int, m: Int, d: Int, h: Int) = ZonedDateTime.of(y, m, d, h, 0, 0, 0, ZoneOffset.UTC).toEpochSecond()

    @Test
    fun gridKnowsSeasons() {
        val jan = grid.at(salzburg.first, salzburg.second, 15)
        val jul = grid.at(salzburg.first, salzburg.second, 196)
        assertTrue("jan max ${jan.max}", jan.max in -6.0..8.0)
        assertTrue("jul max ${jul.max}", jul.max in 18.0..30.0)
        assertTrue(jul.min < jul.max && jan.min < jan.max)
        assertTrue(jul.mm > 0)
    }

    @Test
    fun sunriseInSalzburgInJune() {
        val (rise, set) = Sun.riseSet(t(2026, 6, 21, 0), salzburg.first, salzburg.second)!!
        val riseUtc = (rise - t(2026, 6, 21, 0)) / 60
        val setUtc = (set - t(2026, 6, 21, 0)) / 60
        assertTrue("rise $riseUtc", riseUtc in 180L..200L)   // about 05:08 local, 03:08 UTC
        assertTrue("set $setUtc", setUtc in 1140L..1165L)   // about 21:14 local, 19:14 UTC
    }

    private fun saved(fetchedAt: Long, temp: Double): Forecast {
        val hours = List(72) { Hour(fetchedAt - fetchedAt % 3600 + it * 3600L, temp, 3, 20, 0.0, true) }
        val mid = fetchedAt - fetchedAt % 86_400
        val days = List(3) { Day(mid + it * 86_400L, temp - 3, temp + 3, 3, mid + it * 86_400L + 4 * 3600, mid + it * 86_400L + 19 * 3600, 20, 3.0) }
        val c = Current(fetchedAt, temp, temp - 1, 3, true, 0.0, 12.0, 200, 25.0, 60, 1012.0, 80, 20000.0, 2.0)
        return Forecast(salzburg.first, salzburg.second, 0, "UTC", c, hours, days, null, null, fetchedAt)
    }

    @Test
    fun followsTheSavedForecastThenTheNormals() {
        val fetched = t(2026, 12, 20, 8)
        val now = fetched + 30 * 3600
        val f = Offline.build(Offline.Inputs(salzburg.first, salzburg.second, saved(fetched, 4.0), null, grid, Skill()), now)
        assertEquals(Source.SAVED, f.source)
        assertEquals(48, f.hours.size)
        assertEquals(10, f.days.size)
        assertEquals(4.0, f.hours.first().temp, 1e-6)
        assertEquals(4.0, f.current.temp, 1e-6)
        // Past the saved three days: normals for late December, not the saved 4 degrees forever
        val far = f.days.last()
        assertTrue("far day ${far.min}..${far.max}", far.max < 8 && far.min > -12)
        assertTrue(far.sunrise in far.time..far.time + 86_400)
    }

    @Test
    fun learnedErrorIsTakenOff() {
        val skill = Skill()
        repeat(6) { skill.learn(30 * 3600L, predicted = 6.0, actual = 4.0) }
        assertTrue("bias ${skill.of(30 * 3600L)}", skill.of(30 * 3600L) in 1.5..2.0)
        val fetched = t(2026, 12, 20, 8)
        val f = Offline.build(Offline.Inputs(salzburg.first, salzburg.second, saved(fetched, 6.0), null, grid, skill), fetched + 30 * 3600)
        assertTrue("corrected ${f.current.temp}", f.current.temp in 4.0..4.6)
        assertEquals(6, f.learned)
    }

    @Test
    fun climateOnlyWhenNothingWasSaved() {
        val now = t(2026, 7, 15, 13)
        val f = Offline.build(Offline.Inputs(salzburg.first, salzburg.second, null, null, grid, Skill()), now)
        assertEquals(Source.CLIMATE, f.source)
        assertTrue("afternoon ${f.current.temp}", f.current.temp in 15.0..30.0)
        val night = f.hours.first { (it.time / 3600) % 24 == 2L }
        assertTrue("night colder", night.temp < f.current.temp)
    }
}
