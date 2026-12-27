package io.github.aloft.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.aloft.R
import io.github.aloft.data.Alert
import io.github.aloft.data.Repository
import io.github.aloft.data.Sky
import io.github.aloft.data.Snapshot
import io.github.aloft.scene.Demo
import io.github.aloft.scene.SceneParams
import io.github.aloft.scene.WeatherScene
import java.time.ZoneId
import kotlinx.coroutines.delay

private val Side = Modifier.padding(horizontal = 12.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    snapshot: Snapshot?,
    refreshing: Boolean,
    error: String?,
    demo: Demo,
    needsPermission: Boolean,
    hasToken: Boolean,
    onRefresh: () -> Unit,
    onAskLocation: () -> Unit,
    onSettings: () -> Unit,
    onFlyover: () -> Unit,
    onSearch: () -> Unit,
    onLocationSettings: () -> Unit,
) {
    val now = rememberNow()
    val surface = MaterialTheme.colorScheme.surface
    val list = rememberLazyListState()
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 } }
    val shade by animateFloatAsState(if (scrolled) 1f else 0f, label = "shade")

    Box(Modifier.fillMaxSize().background(surface)) {
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val heroHeight = (maxHeight * 0.54f).coerceIn(280.dp, 560.dp)
                LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item("top") { TopRow(snapshot, onSearch, onSettings, onFlyover) }
                    if (snapshot == null) {
                        item("empty") { EmptyState(needsPermission, error, onAskLocation, onLocationSettings, onSearch) }
                    } else {
                        val f = snapshot.forecast
                        val zone = Format.zone(f.timezone)
                        item("hero") { Hero(snapshot, SceneParams.from(f, now, demo), demo, Side.height(heroHeight)) }
                        items(snapshot.alerts, key = { "alert" + it.event + it.onset }) { AlertCard(it, zone, Side) }
                        item("facts") { Facts(f, Side) }
                        item("nowcast") { NowcastCard(f, now, Side) }
                        item("hourly") { Hourly(f, now, zone) }
                        item("flyover") { FlyoverCard(snapshot.place?.name ?: "", hasToken, onFlyover, Side) }
                        item("daily") { Daily(f, zone) }
                        item("details") { Details(f, now, zone, Side) }
                        item("credits") { Credits(snapshot, Modifier.padding(horizontal = 28.dp, vertical = 12.dp)) }
                    }
                    item("bottom") { Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars).height(12.dp)) }
                }
            }
        }
        // Keeps the clock and icons readable when cards scroll under them, fading out softly.
        Column(Modifier.fillMaxWidth().graphicsLayer { alpha = shade }) {
            Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(surface.copy(alpha = 0.94f)))
            Box(Modifier.fillMaxWidth().height(20.dp).background(Brush.verticalGradient(listOf(surface.copy(alpha = 0.94f), surface.copy(alpha = 0f)))))
        }
    }
}

/** The current time, ticking once a minute so "now" never goes stale on an open screen. */
@Composable
private fun rememberNow(): Long {
    val now by produceState(System.currentTimeMillis() / 1000) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            value = System.currentTimeMillis() / 1000
        }
    }
    return now
}
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TopRow(snapshot: Snapshot?, onSearch: () -> Unit, onSettings: () -> Unit, onFlyover: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Side.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(top = 8.dp).height(56.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BouncyCard(onSearch, Modifier.weight(1f).fillMaxHeight(), colors.surfaceContainerHigh, shape = CircleShape) {
            Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LocationOn, null, tint = colors.primary)
                Spacer(Modifier.width(10.dp))
                Text(
                    snapshot?.place?.name ?: stringResource(R.string.choose_city),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (snapshot != null) {
            BouncyCard(onFlyover, Modifier.size(56.dp), colors.primary, colors.onPrimary, MaterialShapes.Cookie4Sided.toShape()) {
                Box(contentAlignment = Alignment.Center) {
                    Text("3D", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }
        BouncyCard(onSettings, Modifier.size(56.dp), colors.surfaceContainerHigh, shape = CircleShape) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Settings, stringResource(R.string.settings)) }
        }
    }
}

/** The living photo of the town in a big rounded frame, with the temperature set large on it. */
@Composable
private fun Hero(snapshot: Snapshot, scene: SceneParams, demo: Demo, modifier: Modifier) {
    val c = snapshot.forecast.current
    val sky = demo.sky ?: c.sky
    Box(modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)) {
        WeatherScene(snapshot.place?.photo, scene, Modifier.fillMaxSize(), LocalLook.current)
        WeatherBadge(sky, demo.day ?: c.isDay, 104.dp, Modifier.align(Alignment.TopEnd).padding(14.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 24.dp, end = 24.dp, bottom = 20.dp)) {
            Text(
                Format.temp(c.temp), color = Color.White, fontSize = 124.sp, lineHeight = 116.sp,
                fontWeight = FontWeight.Bold, letterSpacing = (-6).sp,
            )
            Text(
                stringResource(Format.skyLabel(sky)), color = Color.White,
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun EmptyState(needsPermission: Boolean, error: String?, onAskLocation: () -> Unit, onLocationSettings: () -> Unit, onSearch: () -> Unit) {
    val message = when {
        needsPermission -> R.string.need_location
        error == Repository.REASON_LOCATION_OFF -> R.string.location_off
        error == Repository.REASON_NO_FIX -> R.string.no_fix
        error != null -> R.string.load_failed
        else -> R.string.loading
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        WeatherBadge(Sky.PARTLY, true, 176.dp)
        Text(
            stringResource(message), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface,
        )
        if (message != R.string.loading) {
            if (message == R.string.need_location) Button(onAskLocation) { Text(stringResource(R.string.allow_location)) }
            if (message == R.string.location_off) Button(onLocationSettings) { Text(stringResource(R.string.turn_on_location)) }
            FilledTonalButton(onSearch) { Text(stringResource(R.string.choose_city)) }
        }
    }
}

@Composable
private fun AlertCard(a: Alert, zone: ZoneId, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val hue = when (a.level) { 4 -> 25f; 3 -> 55f; else -> 92f }
    val dark = LocalDark.current
    val color = if (dark) Palette.tone(0.42f, 0.11f, hue) else Palette.tone(0.89f, 0.10f, hue)
    val ink = if (dark) Palette.tone(0.95f, 0.04f, hue) else Palette.tone(0.30f, 0.08f, hue)
    BouncyCard({ open = !open }, modifier.fillMaxWidth(), color, ink) {
        Column(Modifier.padding(20.dp)) {
            Text(a.headline, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "${Format.weekday(a.onset, zone)} ${Format.hour(a.onset, zone)} – ${Format.weekday(a.expires, zone)} ${Format.hour(a.expires, zone)} · ${a.sender}",
                style = MaterialTheme.typography.bodyMedium,
            )
            AnimatedVisibility(open && a.description.isNotBlank()) {
                Text(a.description, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
}

@Composable
internal fun RangeBar(lo: Double, hi: Double, min: Double, max: Double, modifier: Modifier) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.height(14.dp)) {
        val span = (hi - lo).coerceAtLeast(1.0)
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val x0 = ((min - lo) / span * size.width).toFloat().coerceAtMost(size.width - size.height)
        val x1 = ((max - lo) / span * size.width).toFloat().coerceAtLeast(x0 + size.height)
        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(tempColor(min), tempColor(max)), startX = x0, endX = x1),
            topLeft = Offset(x0, 0f), size = Size(x1 - x0, size.height), cornerRadius = r,
        )
    }
}

/** Cold blue through mild green to hot amber. */
fun tempColor(t: Double): Color = when {
    t <= -10 -> Color(0xFF6F9BFF)
    t <= 0 -> Color(0xFF6FBDF5)
    t <= 10 -> Color(0xFF6FCBA6)
    t <= 20 -> Color(0xFFEFC443)
    t <= 30 -> Color(0xFFF29A3F)
    else -> Color(0xFFEB5F41)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FlyoverCard(name: String, hasToken: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    BouncyCard(onClick, modifier.fillMaxWidth(), colors.tertiaryContainer, colors.onTertiaryContainer, MaterialTheme.shapes.extraLarge) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(72.dp).clip(MaterialShapes.Cookie4Sided.toShape()).background(colors.onTertiaryContainer),
                contentAlignment = Alignment.Center,
            ) { Text("3D", color = colors.tertiaryContainer, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.flyover_title, name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(if (hasToken) R.string.flyover_sub else R.string.flyover_needs_token), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Credits(s: Snapshot, modifier: Modifier) {
    val lines = buildList {
        add(stringResource(R.string.credit_data))
        if (s.alerts.isNotEmpty()) add(stringResource(R.string.credit_alerts))
        s.place?.credit?.let { add(stringResource(R.string.credit_photo, it)) }
    }
    var open by rememberSaveable { mutableStateOf(false) }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BouncyCard({ open = !open }, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, ink = MaterialTheme.colorScheme.onSurfaceVariant) {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.sources), style = MaterialTheme.typography.labelLarge)
                AnimatedVisibility(open) {
                    Text(
                        lines.joinToString("\n\n"), Modifier.padding(top = 10.dp), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
