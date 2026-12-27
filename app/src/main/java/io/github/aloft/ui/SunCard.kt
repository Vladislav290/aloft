package io.github.aloft.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.aloft.R
import io.github.aloft.data.Day
import io.github.aloft.data.Forecast
import io.github.aloft.data.Sky
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object SunMath {
    /** The stretch of day or night that is going on: the sun or the moon travels from [from] to [to]. */
    data class Phase(val night: Boolean, val from: Long, val to: Long) {
        fun progress(t: Long): Float = ((t - from).toFloat() / (to - from).coerceAtLeast(1)).coerceIn(0f, 1f)
    }

    fun phase(days: List<Day>, now: Long): Phase? {
        val today = days.lastOrNull { it.time <= now } ?: days.firstOrNull() ?: return null
        if (today.sunset <= today.sunrise) return null
        return when {
            // Yesterday is not in the forecast; its sunset is within a couple of minutes of today's.
            now < today.sunrise -> Phase(true, today.sunset - 86_400, today.sunrise)
            now < today.sunset -> Phase(false, today.sunrise, today.sunset)
            else -> Phase(true, today.sunset, days.firstOrNull { it.sunrise > now }?.sunrise ?: (today.sunrise + 86_400))
        }
    }

    /** Whole local hours strictly inside the phase, paired with the hour of the day. */
    fun hours(p: Phase, utcOffset: Int): List<Pair<Long, Int>> {
        val first = Math.floorDiv(p.from + utcOffset, 3600L) + 1
        return generateSequence(first) { it + 1 }
            .map { (it * 3600 - utcOffset) to Math.floorMod(it, 24L).toInt() }
            .takeWhile { it.first < p.to }
            .toList()
    }
}

private val Sun = Color(0xFFF6B23C)

/**
 * An arc with the hours marked along it. By day the sun climbs it from sunrise to sunset, after
 * dark the moon takes over from sunset to sunrise. A tap lets it travel there again.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SunCard(f: Forecast, now: Long, zone: ZoneId) {
    val phase = SunMath.phase(f.days, now) ?: return
    val colors = MaterialTheme.colorScheme
    var open by rememberSaveable { mutableStateOf(false) }
    var taps by remember { mutableIntStateOf(0) }
    val travel = remember { Animatable(0f) }
    LaunchedEffect(taps) {
        travel.snapTo(0f)
        travel.animateTo(1f, tween(1500, easing = FastOutSlowInEasing))
    }
    val measurer = rememberTextMeasurer()
    val hourStyle = MaterialTheme.typography.labelMedium.copy(color = colors.onSurfaceVariant)
    val hours = remember(phase, f.utcOffset) { SunMath.hours(phase, f.utcOffset) }

    BouncyCard({ open = !open; taps++ }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(176.dp), contentAlignment = Alignment.BottomCenter) {
                val badge = 50.dp
                val inset = badge / 2
                val rx = maxWidth / 2 - inset
                val ry = maxHeight - badge
                val k = phase.progress(now) * travel.value
                val light = if (phase.night) colors.primary else Sun

                Canvas(Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2, size.height - inset.toPx())
                    val r = Size(rx.toPx(), ry.toPx())
                    fun on(part: Float, inward: Float): Offset {
                        val a = PI * (1 + part)
                        return Offset(c.x + (r.width - inward) * cos(a).toFloat(), c.y + (r.height - inward) * sin(a).toFloat())
                    }
                    val line = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
                    val corner = Offset(c.x - r.width, c.y - r.height)
                    val oval = Size(r.width * 2, r.height * 2)
                    drawArc(colors.surfaceContainerHighest, 180f, 180f, false, corner, oval, style = line)
                    drawArc(light, 180f, (180f * k).coerceAtLeast(0.5f), false, corner, oval, style = line)

                    // The hour grid: a tick for every hour, a longer one with its number every third.
                    for ((t, h) in hours) {
                        val part = phase.progress(t)
                        val major = h % 3 == 0
                        val ink = if (part <= k) light else colors.outlineVariant
                        drawLine(ink, on(part, 12.dp.toPx()), on(part, (if (major) 20.dp else 16.dp).toPx()), 2.5.dp.toPx(), StrokeCap.Round)
                        if (major) {
                            val label = measurer.measure("%02d".format(h), hourStyle)
                            val at = on(part, 33.dp.toPx())
                            drawText(label, topLeft = Offset(at.x - label.size.width / 2f, at.y - label.size.height / 2f))
                        }
                    }
                }

                val left = phase.to - now
                Column(Modifier.padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        stringResource(if (phase.night) R.string.until_sunrise else R.string.until_sunset),
                        style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.hours_minutes, (left / 3600).toInt(), (left % 3600 / 60).toInt()),
                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                    )
                }

                val a = PI * (1 + k)
                Box(
                    Modifier.align(Alignment.TopStart).offset(rx + rx * cos(a).toFloat(), ry + ry * sin(a).toFloat()).size(badge),
                    contentAlignment = Alignment.Center,
                ) {
                    if (phase.night) {
                        WeatherBadge(Sky.CLEAR, false, badge, color = colors.primaryContainer, turning = false)
                    } else {
                        Box(Modifier.fillMaxSize().clip(MaterialShapes.Sunny.toShape()).background(Sun))
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                val rise = stringResource(R.string.sunrise)
                val set = stringResource(R.string.sunset)
                SunTime(if (phase.night) set else rise, Format.hour(phase.from, zone), Alignment.Start)
                SunTime(if (phase.night) rise else set, Format.hour(phase.to, zone), Alignment.End)
            }
            AnimatedVisibility(open) {
                val day = f.today ?: return@AnimatedVisibility
                val length = day.sunset - day.sunrise
                val diff = f.days.getOrNull(1)?.let { ((it.sunset - it.sunrise - length) / 60f).roundToInt() } ?: 0
                val change = when {
                    diff > 0 -> stringResource(R.string.day_longer, diff)
                    diff < 0 -> stringResource(R.string.day_shorter, abs(diff))
                    else -> stringResource(R.string.day_same)
                }
                Text(
                    stringResource(R.string.day_length, (length / 3600).toInt(), (length % 3600 / 60).toInt()) + "\n" + change,
                    Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SunTime(label: String, time: String, align: Alignment.Horizontal) {
    Column(horizontalAlignment = align) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(time, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    }
}