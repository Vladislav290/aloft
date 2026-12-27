package io.github.aloft

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.aloft.data.Look
import io.github.aloft.data.Sky
import io.github.aloft.ui.Mood
import io.github.aloft.ui.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteTest {
    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance() + 0.05f
        val y = b.luminance() + 0.05f
        return maxOf(x, y) / minOf(x, y)
    }

    @Test
    fun textIsReadableInEveryWeather() {
        val schemes = Mood.entries.flatMap { m -> listOf(Triple(m, "light", Palette.scheme(m, false)), Triple(m, "dark", Palette.scheme(m, true)), Triple(m, "amoled", Palette.amoled(m))) }
        for ((mood, dark, s) in schemes) {
            val pairs = mapOf(
                "primary" to (s.primary to s.onPrimary),
                "primaryContainer" to (s.primaryContainer to s.onPrimaryContainer),
                "secondaryContainer" to (s.secondaryContainer to s.onSecondaryContainer),
                "tertiaryContainer" to (s.tertiaryContainer to s.onTertiaryContainer),
                "surface" to (s.surface to s.onSurface),
                "surfaceContainerHigh" to (s.surfaceContainerHigh to s.onSurfaceVariant),
            )
            for ((name, p) in pairs) {
                val c = contrast(p.first, p.second)
                assertTrue("$mood dark=$dark $name contrast $c", c >= 4.5f)
            }
        }
    }

    @Test
    fun amoledIsTrueBlack() {
        for (m in Mood.entries) {
            assertEquals(Color.Black, Palette.amoled(m).surface)
            assertEquals(Color.Black, Palette.amoled(m).background)
        }
    }

    @Test
    fun frameBudgetFollowsTheChosenRate() {
        // On a 120 Hz screen frames come every 8.3 ms: none may be skipped at 120, every other one at 60.
        assertTrue(Look(fps = 120).frameNanos(true) < 8_333_333L)
        assertTrue(Look(fps = 60).frameNanos(true) in 8_333_334L..16_666_666L)
        assertTrue(Look(fps = 30).frameNanos(true) in 16_666_667L..33_333_333L)
        assertTrue(Look(fps = 60).frameNanos(false) > Look(fps = 60).frameNanos(true))
    }

    @Test
    fun moodFollowsSkyAndTime() {
        assertEquals(Mood.SUNNY, Mood.of(Sky.CLEAR, true))
        assertEquals(Mood.NIGHT, Mood.of(Sky.CLOUDY, false))
        assertEquals(Mood.RAIN, Mood.of(Sky.DRIZZLE, false))
        assertEquals(Mood.SNOW, Mood.of(Sky.SNOW, true))
    }
}