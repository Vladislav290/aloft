package io.github.aloft.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import io.github.aloft.R
import io.github.aloft.data.ConfidenceLevel
import io.github.aloft.data.Day
import io.github.aloft.data.Forecast
import io.github.aloft.data.Hour
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A card that gives under the finger and springs back, with a light tick. The bounce also runs
 * on the click itself, because a quick tap is over before a press animation can be seen.
 */
@Composable
fun BouncyCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    ink: Color = MaterialTheme.colorScheme.onSurface,
    shape: Shape = MaterialTheme.shapes.large,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.95f else 1f, spring(0.5f, Spring.StiffnessMedium), label = "press")
    val bounce = remember { Animatable(1f) }
    var taps by remember { mutableIntStateOf(0) }
    val haptics = LocalHapticFeedback.current
    val ticks = LocalLook.current.haptics
    LaunchedEffect(taps) {
        if (taps > 0) {
            bounce.animateTo(0.94f, tween(70))
            bounce.animateTo(1f, spring(0.38f, Spring.StiffnessMediumLow))
        }
    }
    val tint by animateColorAsState(color, tween(350), label = "tint")
    val inkTint by animateColorAsState(ink, tween(350), label = "ink")
    Surface(
        onClick = {
            if (ticks) haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            taps++
            onClick()
        },
        modifier = modifier.graphicsLayer {
            val s = press * bounce.value
            scaleX = s
            scaleY = s
        },
        shape = shape, color = tint, contentColor = inkTint, interactionSource = source, content = content,
    )
}

/** Opens and closes a detail with the same springy feel everywhere. */
@Composable
private fun Reveal(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible, modifier,
        enter = expandVertically(spring(0.75f, Spring.StiffnessMediumLow)) + fadeIn(),
        exit = shrinkVertically(spring(1f, Spring.StiffnessMediumLow)) + fadeOut(tween(120)),
    ) { content() }
}

// ---- Feels like, high, low, and how sure the forecast is ----

@Composable
fun Facts(f: Forecast, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    var open by rememberSaveable { mutableIntStateOf(-1) }
    var sure by rememberSaveable { mutableStateOf(false) }
    val toggle = { i: Int -> open = if (open == i) -1 else i }
    val today = f.today
    val tomorrow = f.days.getOrNull(1)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Fact(stringResource(R.string.feels_short), Format.temp(f.current.feels), colors.secondaryContainer, colors.onSecondaryContainer, 32.dp, 12.dp, open == 0) { toggle(0) }
                if (today != null) {
                    Fact(stringResource(R.string.high), Format.temp(today.max), colors.tertiaryContainer, colors.onTertiaryContainer, 12.dp, 12.dp, open == 1) { toggle(1) }
                    Fact(stringResource(R.string.low), Format.temp(today.min), colors.primaryContainer, colors.onPrimaryContainer, 12.dp, 32.dp, open == 2) { toggle(2) }
                }
            }
            Reveal(open >= 0) {
                val text = when (open) {
                    1 -> if (today != null && tomorrow != null) tomorrowText(tomorrow.max, today.max) else ""
                    2 -> if (today != null && tomorrow != null) tomorrowText(tomorrow.min, today.min) else ""
                    else -> stringResource(R.string.feels_why, f.current.wind.roundToInt(), f.current.humidity)
                }
                // Keeps the last text while closing, so the panel does not jump to another one.
                var shown by remember { mutableStateOf(text) }
                if (open >= 0) shown = text
                Surface(Modifier.padding(top = 8.dp).fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerHigh) {
                    AnimatedContent(shown, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "fact") {
                        Text(it, Modifier.padding(horizontal = 20.dp, vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        if (f.source != io.github.aloft.data.Source.LIVE) {
            var why by rememberSaveable { mutableStateOf(false) }
            val at = java.time.Instant.ofEpochSecond(f.fetchedAt).atZone(java.time.ZoneOffset.ofTotalSeconds(f.utcOffset))
                .format(java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm"))
            BouncyCard({ why = !why }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp)) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(colors.outline))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            if (f.source == io.github.aloft.data.Source.SAVED) stringResource(R.string.offline_saved, at) else stringResource(R.string.offline_climate),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    Reveal(why) {
                        Text(
                            stringResource(R.string.offline_why, f.learned), Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        f.confidence?.let { conf ->
            val (label, dot) = when (conf.level) {
                ConfidenceLevel.HIGH -> R.string.conf_high to Color(0xFF3FA65A)
                ConfidenceLevel.MEDIUM -> R.string.conf_medium to Color(0xFFE0A526)
                ConfidenceLevel.LOW -> R.string.conf_low to Color(0xFFE06A45)
            }
            val spread = "±" + String.format("%.1f", conf.tempSpread) + "°"
            BouncyCard({ sure = !sure }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp)) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(dot))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(label, spread, conf.models), style = MaterialTheme.typography.bodyLarge)
                    }
                    Reveal(sure) {
                        Text(
                            stringResource(R.string.conf_why, conf.models, spread), Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun tomorrowText(tomorrow: Double, today: Double): String {
    val diff = tomorrow.roundToInt() - today.roundToInt()
    return when {
        diff == 0 -> stringResource(R.string.tomorrow_same, Format.temp(tomorrow))
        diff > 0 -> stringResource(R.string.tomorrow_warmer, Format.temp(tomorrow), abs(diff))
        else -> stringResource(R.string.tomorrow_colder, Format.temp(tomorrow), abs(diff))
    }
}

/** The chosen tile grows and turns rounder while its neighbours make room. */
@Composable
private fun RowScope.Fact(label: String, value: String, color: Color, ink: Color, left: Dp, right: Dp, selected: Boolean, onClick: () -> Unit) {
    val weight by animateFloatAsState(if (selected) 1.35f else 1f, spring(0.55f, Spring.StiffnessMediumLow), label = "weight")
    val l by animateDpAsState(if (selected) 40.dp else left, label = "left")
    val r by animateDpAsState(if (selected) 40.dp else right, label = "right")
    BouncyCard(onClick, Modifier.weight(weight).fillMaxHeight(), color, ink, RoundedCornerShape(l, r, r, l)) {
        Column(Modifier.padding(vertical = 14.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

// ---- Rain in the next hours ----

@Composable
fun NowcastCard(f: Forecast, now: Long, modifier: Modifier) {
    val n = f.nowcast ?: return
    val colors = MaterialTheme.colorScheme
    val ink = colors.onPrimaryContainer
    val snow = f.current.temp <= 0.5
    val stops = n.rainStopsIn(now)
    val starts = n.rainStartsIn(now)
    val minutes = { s: Long -> ((s + 59) / 60).toInt().coerceAtLeast(1) }
    val headline = when {
        stops != null -> stringResource(if (snow) R.string.snow_stops_in else R.string.rain_stops_in, minutes(stops))
        starts == 0L -> stringResource(if (snow) R.string.snow_now else R.string.rain_now)
        starts != null -> stringResource(if (snow) R.string.snow_in else R.string.rain_in, minutes(starts))
        else -> stringResource(R.string.dry_3h)
    }
    var open by rememberSaveable { mutableStateOf(false) }
    var waves by remember { mutableIntStateOf(0) }
    val wave = remember { Animatable(0f) }
    LaunchedEffect(waves) {
        if (waves > 0) {
            wave.snapTo(0f)
            wave.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        }
    }
    BouncyCard({ open = !open; waves++ }, modifier.fillMaxWidth(), colors.primaryContainer, ink) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            Text(headline, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            val values = n.mm
            val wet = values.any { it >= 0.05 }
            Canvas(Modifier.fillMaxWidth().height(if (wet) 78.dp else 28.dp)) {
                val slot = size.width / values.size
                val w = (slot * 0.62f).coerceAtMost(22.dp.toPx())
                values.forEachIndexed { i, v ->
                    // A hump that travels along the row lifts each column in turn.
                    val d = (wave.value * (values.size + 5) - 2.5f - i) / 1.6f
                    val lift = if (wave.value > 0f && wave.value < 1f) (1f - d * d).coerceAtLeast(0f) else 0f
                    val dry = v < 0.05
                    val width = if (dry) 12.dp.toPx() * (1f + 0.35f * lift) else w
                    val full = size.height - 10.dp.toPx()
                    val height = if (dry) width else (sqrt((v / 2.0).coerceAtMost(1.0)).toFloat() * full).coerceAtLeast(w * 1.4f)
                    drawRoundRect(
                        color = ink.copy(alpha = if (dry) 0.24f + 0.76f * lift else 1f),
                        topLeft = Offset(i * slot + (slot - width) / 2, size.height - height - lift * 10.dp.toPx()),
                        size = Size(width, height), cornerRadius = CornerRadius(width / 2),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(R.string.now_short, R.string.plus_1h, R.string.plus_2h, R.string.plus_3h).forEach {
                    Text(stringResource(it), style = MaterialTheme.typography.labelLarge, color = ink.copy(alpha = 0.75f))
                }
            }
            Reveal(open) {
                val next = f.upcoming(now, 48).firstOrNull { it.precip >= 0.1 }
                val zone = Format.zone(f.timezone)
                Text(
                    when {
                        wet -> stringResource(R.string.rain_total, String.format("%.1f", n.total))
                        next != null -> stringResource(R.string.rain_next, "${Format.weekday(next.time, zone)} ${Format.hour(next.time, zone)}")
                        else -> stringResource(R.string.rain_none_2d)
                    },
                    Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

// ---- Hours ----

@Composable
fun Hourly(f: Forecast, now: Long, zone: ZoneId) {
    val colors = MaterialTheme.colorScheme
    val hours = f.upcoming(now, 25)
    var picked by rememberSaveable { mutableStateOf<Long?>(null) }
    val chosen = hours.indexOfFirst { it.time == picked }
    Column {
        SectionTitle(stringResource(R.string.hourly), Modifier.padding(bottom = 10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(hours, key = { _, h -> h.time }) { i, h ->
                val first = i == 0
                val on = if (chosen >= 0) i == chosen else first
                val width by animateDpAsState(if (i == chosen) 84.dp else 68.dp, spring(0.5f, Spring.StiffnessMediumLow), label = "width")
                BouncyCard(
                    { picked = if (picked == h.time) null else h.time }, Modifier.width(width),
                    if (on) colors.primary else colors.surfaceContainer, if (on) colors.onPrimary else colors.onSurface, CircleShape,
                ) {
                    Column(Modifier.padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (first) stringResource(R.string.now) else Format.hourShort(h.time, zone),
                            style = MaterialTheme.typography.labelLarge, maxLines = 1,
                        )
                        Spacer(Modifier.height(10.dp))
                        Glyph(
                            if (first) f.current.sky else h.sky, if (first) f.current.isDay else h.isDay, 34.dp,
                            onLight = if (on) LocalDark.current else !LocalDark.current,
                        )
                        Text(
                            if (h.pop >= 20) "${h.pop}%" else " ", style = MaterialTheme.typography.labelMedium,
                            color = if (on) colors.onPrimary else colors.primary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(Format.temp(if (first) f.current.temp else h.temp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        var shown by remember { mutableStateOf<Hour?>(null) }
        if (chosen >= 0) shown = hours[chosen]
        Reveal(chosen >= 0, Modifier.padding(horizontal = 12.dp)) {
            shown?.let { HourPanel(it, hours.firstOrNull()?.time == it.time, f, zone) }
        }
    }
}

@Composable
private fun HourPanel(hour: Hour, isNow: Boolean, f: Forecast, zone: ZoneId) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.padding(top = 8.dp).fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh) {
        AnimatedContent(
            hour,
            transitionSpec = {
                // Later hours come in from below, earlier ones from above.
                val dir = if (targetState.time > initialState.time) 1 else -1
                (slideInVertically { it * dir / 3 } + fadeIn()) togetherWith (slideOutVertically { -it * dir / 3 } + fadeOut()) using SizeTransform(clip = false)
            },
            label = "hour",
        ) { h ->
            val sky = if (isNow && h == hour) f.current.sky else h.sky
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                WeatherBadge(sky, h.isDay, 72.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("${Format.weekday(h.time, zone)}, ${Format.hour(h.time, zone)}", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    Text(stringResource(Format.skyLabel(sky)), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.hour_rain, h.pop, String.format("%.1f", h.precip)),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    )
                }
                Text(Format.temp(if (isNow && h == hour) f.current.temp else h.temp), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ---- Days ----

/** Days as one segmented list: big corners outside, small ones where the rows meet. */
@Composable
fun Daily(f: Forecast, zone: ZoneId) {
    val lo = f.days.minOfOrNull { it.min } ?: return
    val hi = f.days.maxOf { it.max }
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    Column {
        SectionTitle(stringResource(R.string.ten_days), Modifier.padding(bottom = 10.dp))
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            f.days.forEachIndexed { i, d ->
                DayRow(d, i == 0, i == f.days.lastIndex, open == d.time, lo, hi, zone) { open = if (open == d.time) null else d.time }
            }
        }
    }
}

@Composable
private fun DayRow(d: Day, first: Boolean, last: Boolean, open: Boolean, lo: Double, hi: Double, zone: ZoneId, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // An open day pulls away from the list and becomes a card of its own.
    val top by animateDpAsState(if (first || open) 32.dp else 8.dp, label = "top")
    val bottom by animateDpAsState(if (last || open) 32.dp else 8.dp, label = "bottom")
    // The spring swings past its target; padding must not follow it below zero.
    val gap by animateDpAsState(if (open) 6.dp else 0.dp, spring(0.6f, Spring.StiffnessMediumLow), label = "gap")
    val color = if (open) colors.primaryContainer else if (first) colors.secondaryContainer else colors.surfaceContainer
    val ink = if (open) colors.onPrimaryContainer else if (first) colors.onSecondaryContainer else colors.onSurface
    BouncyCard(onClick, Modifier.fillMaxWidth().padding(vertical = gap.coerceAtLeast(0.dp)), color, ink, RoundedCornerShape(top, top, bottom, bottom)) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(84.dp)) {
                    Text(
                        if (first) stringResource(R.string.today) else Format.weekday(d.time, zone),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    )
                    if (d.pop >= 20) Text("${d.pop}%", style = MaterialTheme.typography.labelMedium, color = if (open) ink else colors.primary)
                }
                Glyph(d.sky, true, 34.dp)
                Text(Format.temp(d.min), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End, modifier = Modifier.width(46.dp).graphicsLayer { alpha = 0.75f })
                RangeBar(lo, hi, d.min, d.max, Modifier.weight(1f).padding(horizontal = 10.dp))
                Text(Format.temp(d.max), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(40.dp))
            }
            Reveal(open) {
                Column(Modifier.padding(top = 10.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(Format.skyLabel(d.sky)), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DayFact(stringResource(R.string.rain_chance), "${d.pop}%", ink)
                        DayFact(stringResource(R.string.uv_short), "${d.uvMax.roundToInt()}", ink)
                        DayFact(stringResource(R.string.sunrise), Format.hour(d.sunrise, zone), ink)
                        DayFact(stringResource(R.string.sunset), Format.hour(d.sunset, zone), ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.DayFact(label: String, value: String, ink: Color) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(ink.copy(alpha = 0.12f)).padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

// ---- Wind, UV, humidity, pressure, sun ----

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun Details(f: Forecast, now: Long, zone: ZoneId, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val c = f.current
    val points = stringArrayResource(R.array.compass)
    val kmh = stringResource(R.string.kmh)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val windWhy = when {
                c.wind < 12 -> R.string.wind_calm
                c.wind < 39 -> R.string.wind_breeze
                c.wind < 62 -> R.string.wind_strong
                else -> R.string.wind_storm
            }
            Tile(
                stringResource(R.string.wind), "${c.wind.roundToInt()} $kmh",
                "${Format.compass(c.windDir, points)} · ${stringResource(R.string.gusts).lowercase()} ${c.gusts.roundToInt()}",
                stringResource(windWhy), colors.secondaryContainer, colors.onSecondaryContainer,
            ) { turn ->
                Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(54.dp).rotate(-turn).clip(MaterialShapes.Cookie9Sided.toShape()).background(colors.onSecondaryContainer))
                    // The direction is where wind comes from; the arrow shows where it blows.
                    Canvas(Modifier.size(26.dp).rotate(c.windDir + 180f + turn)) {
                        val w = 4.dp.toPx()
                        val x = size.width / 2
                        val ink = colors.secondaryContainer
                        drawLine(ink, Offset(x, size.height - w), Offset(x, w), w, StrokeCap.Round)
                        drawLine(ink, Offset(x, w), Offset(x - size.width * 0.32f, size.height * 0.42f), w, StrokeCap.Round)
                        drawLine(ink, Offset(x, w), Offset(x + size.width * 0.32f, size.height * 0.42f), w, StrokeCap.Round)
                    }
                }
            }
            val uv = (f.today?.uvMax ?: c.uv).roundToInt()
            Tile(
                stringResource(R.string.uv), "$uv", stringResource(if (uv < 3) R.string.uv_low else if (uv < 6) R.string.uv_mid else R.string.uv_high),
                stringResource(if (uv < 3) R.string.uv_why_low else if (uv < 6) R.string.uv_why_mid else R.string.uv_why_high),
                colors.tertiaryContainer, colors.onTertiaryContainer,
            ) { turn -> Box(Modifier.size(54.dp).rotate(turn).clip(MaterialShapes.Sunny.toShape()).background(colors.onTertiaryContainer)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(
                stringResource(R.string.humidity), "${c.humidity}%", "",
                stringResource(if (c.humidity < 35) R.string.humid_dry else if (c.humidity < 70) R.string.humid_ok else R.string.humid_damp),
                colors.primaryContainer, colors.onPrimaryContainer,
            ) { turn -> Gauge(c.humidity / 100f, turn, -90f, 360f, colors.onPrimaryContainer, colors.onPrimaryContainer.copy(alpha = 0.2f)) }
            Tile(
                stringResource(R.string.pressure), "${c.pressure.roundToInt()} ${stringResource(R.string.hpa)}",
                "${stringResource(R.string.visibility)} ${(c.visibility / 1000).roundToInt()} ${stringResource(R.string.km)}",
                stringResource(if (c.pressure < 1005) R.string.press_low else if (c.pressure < 1020) R.string.press_mid else R.string.press_high),
                colors.surfaceContainerHigh, colors.onSurface,
            ) { turn -> Gauge(((c.pressure - 970) / 80).coerceIn(0.02, 1.0).toFloat(), turn, 135f, 270f, colors.primary, colors.surfaceContainerHighest) }
        }
        SunCard(f, now, zone)
    }
}

/** An arc that empties and refills as [turn] goes from 0 to 360. */
@Composable
private fun Gauge(value: Float, turn: Float, start: Float, sweep: Float, color: Color, track: Color) {
    Canvas(Modifier.size(54.dp)) {
        val w = 9.dp.toPx()
        val s = Size(size.width - w, size.height - w)
        val at = Offset(w / 2, w / 2)
        val k = if (turn <= 0f || turn >= 360f) 1f else turn / 360f
        drawArc(track, start, sweep, false, at, s, style = Stroke(w, cap = StrokeCap.Round))
        drawArc(color, start, (sweep * value * k).coerceAtLeast(1f), false, at, s, style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** Tapping swaps the number for what it means, and spins the shape once. */
@Composable
private fun RowScope.Tile(label: String, value: String, note: String, why: String, color: Color, ink: Color, art: @Composable (Float) -> Unit) {
    var flipped by rememberSaveable { mutableStateOf(false) }
    var taps by remember { mutableIntStateOf(0) }
    val turn = remember { Animatable(0f) }
    LaunchedEffect(taps) {
        if (taps > 0) {
            turn.snapTo(0f)
            turn.animateTo(360f, tween(900, easing = FastOutSlowInEasing))
            turn.snapTo(0f)
        }
    }
    BouncyCard({ flipped = !flipped; taps++ }, Modifier.weight(1f).height(188.dp), color, ink) {
        Column(Modifier.padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.weight(1f))
                art(turn.value)
            }
            AnimatedContent(
                flipped, Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomStart,
                transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
                label = "tile",
            ) { explained ->
                Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
                    if (explained) {
                        Text(why, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    } else {
                        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                        if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
