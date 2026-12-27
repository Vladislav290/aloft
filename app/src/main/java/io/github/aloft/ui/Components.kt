package io.github.aloft.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aloft.data.Sky

/** A solid tonal card with generous corners. */
@Composable
fun TonalCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    shape: Shape = MaterialTheme.shapes.large,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier, shape = shape, color = color) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), content = content)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier.padding(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 2.dp),
        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
fun Glyph(sky: Sky, day: Boolean, size: Dp, modifier: Modifier = Modifier, onLight: Boolean = !LocalDark.current) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bitmap = remember(sky, day, px, onLight) { WeatherGlyph.bitmap(sky, day, px, onLight).asImageBitmap() }
    Image(bitmap, contentDescription = null, modifier = modifier.size(size))
}

/** The weather glyph on its own Material shape, which turns very slowly. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WeatherBadge(
    sky: Sky,
    day: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primaryContainer,
    turning: Boolean = true,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        val shape = weatherShape(sky, day).toShape()
        if (turning) {
            val angle by rememberInfiniteTransition(label = "badge")
                .animateFloat(0f, 360f, infiniteRepeatable(tween(60_000, easing = LinearEasing)), label = "angle")
            Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = angle }.clip(shape).background(color))
        } else {
            Box(Modifier.fillMaxSize().clip(shape).background(color))
        }
        Glyph(sky, day, size * 0.56f)
    }
}
