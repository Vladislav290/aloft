package io.github.aloft.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.graphics.shapes.RoundedPolygon
import io.github.aloft.data.Look
import io.github.aloft.data.Sky
import io.github.aloft.data.ThemeMode
import io.github.aloft.scene.Demo
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The sky decides the colour of the whole app: one hue, and how strong it is. */
enum class Mood(val hue: Float, val strength: Float) {
    SUNNY(78f, 1.0f),
    NIGHT(282f, 0.95f),
    CLOUDY(250f, 0.55f),
    RAIN(256f, 1.05f),
    STORM(308f, 1.0f),
    SNOW(225f, 0.7f),
    FOG(190f, 0.5f);

    companion object {
        /** The mood of a scene forced from settings, or null to follow the weather. */
        fun of(demo: Demo): Mood? = when (demo) {
            Demo.AUTO -> null
            Demo.CLEAR, Demo.SUNSET -> SUNNY
            Demo.CLOUDY -> CLOUDY
            Demo.RAIN -> RAIN
            Demo.STORM -> STORM
            Demo.SNOW -> SNOW
            Demo.FOG -> FOG
            Demo.NIGHT -> NIGHT
        }

        fun of(sky: Sky, day: Boolean): Mood = when (sky) {
            Sky.STORM -> STORM
            Sky.SNOW -> SNOW
            Sky.DRIZZLE, Sky.RAIN, Sky.HEAVY_RAIN, Sky.FREEZING -> RAIN
            Sky.FOG -> FOG
            else -> if (!day) NIGHT else if (sky == Sky.CLOUDY) CLOUDY else SUNNY
        }
    }
}

object Palette {
    /** A colour by perceived lightness, so every hue gets the same contrast at the same role. */
    fun tone(lightness: Float, chroma: Float, hue: Float): Color {
        val rad = hue * PI.toFloat() / 180f
        return Color(lightness, chroma * cos(rad), chroma * sin(rad), 1f, ColorSpaces.Oklab).convert(ColorSpaces.Srgb)
    }

    /** The dark scheme on true black: unlit OLED pixels behind cards that are barely lifted off it. */
    fun amoled(mood: Mood): ColorScheme {
        fun t(l: Float, c: Float) = tone(l, c * mood.strength, mood.hue)
        return scheme(mood, true).copy(
            background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black,
            surfaceContainerLow = t(0.13f, 0.015f), surfaceContainer = t(0.165f, 0.02f),
            surfaceContainerHigh = t(0.20f, 0.024f), surfaceContainerHighest = t(0.27f, 0.028f),
            primaryContainer = t(0.34f, 0.095f), secondaryContainer = t(0.27f, 0.045f),
            tertiaryContainer = tone(0.33f, 0.085f * mood.strength, mood.hue + 65f),
        )
    }

    fun scheme(mood: Mood, dark: Boolean): ColorScheme {
        val h = mood.hue
        val k = mood.strength
        val accent = h + 65f
        fun t(l: Float, c: Float, hue: Float = h) = tone(l, c * k, hue)
        return if (dark) {
            darkColorScheme(
                primary = t(0.84f, 0.11f), onPrimary = t(0.27f, 0.07f),
                primaryContainer = t(0.41f, 0.10f), onPrimaryContainer = t(0.93f, 0.05f),
                secondary = t(0.82f, 0.05f), onSecondary = t(0.28f, 0.04f),
                secondaryContainer = t(0.35f, 0.05f), onSecondaryContainer = t(0.92f, 0.03f),
                tertiary = t(0.84f, 0.10f, accent), onTertiary = t(0.28f, 0.07f, accent),
                tertiaryContainer = t(0.41f, 0.09f, accent), onTertiaryContainer = t(0.93f, 0.05f, accent),
                background = t(0.17f, 0.02f), onBackground = t(0.93f, 0.01f),
                surface = t(0.17f, 0.02f), onSurface = t(0.93f, 0.01f),
                surfaceVariant = t(0.33f, 0.03f), onSurfaceVariant = t(0.80f, 0.025f),
                surfaceContainerLowest = t(0.14f, 0.015f), surfaceContainerLow = t(0.205f, 0.022f),
                surfaceContainer = t(0.235f, 0.025f), surfaceContainerHigh = t(0.275f, 0.028f),
                surfaceContainerHighest = t(0.32f, 0.03f),
                outline = t(0.62f, 0.02f), outlineVariant = t(0.38f, 0.025f),
            )
        } else {
            lightColorScheme(
                primary = t(0.47f, 0.12f), onPrimary = Color.White,
                primaryContainer = t(0.88f, 0.085f), onPrimaryContainer = t(0.29f, 0.08f),
                secondary = t(0.48f, 0.05f), onSecondary = Color.White,
                secondaryContainer = t(0.90f, 0.045f), onSecondaryContainer = t(0.30f, 0.045f),
                tertiary = t(0.48f, 0.11f, accent), onTertiary = Color.White,
                tertiaryContainer = t(0.89f, 0.075f, accent), onTertiaryContainer = t(0.30f, 0.075f, accent),
                background = t(0.975f, 0.012f), onBackground = t(0.22f, 0.015f),
                surface = t(0.975f, 0.012f), onSurface = t(0.22f, 0.015f),
                surfaceVariant = t(0.90f, 0.025f), onSurfaceVariant = t(0.43f, 0.03f),
                surfaceContainerLowest = Color.White, surfaceContainerLow = t(0.96f, 0.016f),
                surfaceContainer = t(0.942f, 0.02f), surfaceContainerHigh = t(0.922f, 0.024f),
                surfaceContainerHighest = t(0.90f, 0.027f),
                outline = t(0.58f, 0.03f), outlineVariant = t(0.83f, 0.025f),
            )
        }
    }
}

/** The Material shape that stands for the weather, behind its glyph. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun weatherShape(sky: Sky, day: Boolean): RoundedPolygon = when (sky) {
    Sky.CLEAR -> if (day) MaterialShapes.Sunny else MaterialShapes.Cookie12Sided
    Sky.PARTLY -> MaterialShapes.Cookie9Sided
    Sky.CLOUDY -> MaterialShapes.Cookie7Sided
    Sky.FOG -> MaterialShapes.Cookie4Sided
    Sky.SNOW -> MaterialShapes.Clover8Leaf
    Sky.STORM -> MaterialShapes.SoftBurst
    else -> MaterialShapes.Clover4Leaf
}

val LocalDark = staticCompositionLocalOf { true }
val LocalLook = staticCompositionLocalOf { Look() }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AloftTheme(mood: Mood, look: Look = LocalLook.current, content: @Composable () -> Unit) {
    val dark = when (look.theme) {
        // After dark the app goes dark with the sky, whatever the system theme is.
        ThemeMode.SYSTEM -> isSystemInDarkTheme() || mood == Mood.NIGHT
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val black = look.theme == ThemeMode.AMOLED
    val scheme = remember(mood, dark, black) { if (black) Palette.amoled(mood) else Palette.scheme(mood, dark) }
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { w ->
            WindowCompat.getInsetsController(w, view).isAppearanceLightStatusBars = !dark
        }
    }
    CompositionLocalProvider(LocalDark provides dark, LocalLook provides look) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            shapes = Shapes(
                small = RoundedCornerShape(16.dp), medium = RoundedCornerShape(24.dp),
                large = RoundedCornerShape(32.dp), extraLarge = RoundedCornerShape(44.dp),
            ),
            content = content,
        )
    }
}
