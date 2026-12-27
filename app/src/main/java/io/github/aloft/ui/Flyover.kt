package io.github.aloft.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.aloft.R
import io.github.aloft.data.Forecast
import io.github.aloft.data.Imagery
import io.github.aloft.scene.Demo
import io.github.aloft.scene.SceneParams
import org.json.JSONObject
import kotlin.math.roundToInt

/** Called from the page's script; its methods are kept by name in proguard-rules.pro. */
class FlyoverBridge(private val ready: () -> Unit, private val error: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onReady() {
        main.post { ready() }
    }

    @JavascriptInterface
    fun onError(message: String) {
        main.post { error(message) }
    }
}

/**
 * The place in 3D: Mapbox GL JS (Standard style with 3D buildings, over open aerial imagery and
 * terrain) in a WebView, so the build needs no secret download token. Light follows the sun at
 * the place and the weather follows the forecast; the slider looks up to a day ahead.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FlyoverScreen(
    token: String,
    lat: Double,
    lon: Double,
    name: String,
    countryCode: String?,
    forecast: Forecast,
    demo: Demo,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    var ready by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val now = remember { System.currentTimeMillis() / 1000 }
    val hours = remember(forecast) { forecast.upcoming(now, 25) }
    var position by remember { mutableFloatStateOf(0f) }
    val index = position.roundToInt().coerceIn(0, (hours.size - 1).coerceAtLeast(0))

    fun sceneAt(i: Int): JSONObject {
        val time = if (i == 0) now else hours[i].time
        val p = if (i == 0) SceneParams.from(forecast, now, demo) else SceneParams.at(forecast, hours[i])
        val light = when {
            i == 0 && demo == Demo.SUNSET -> "dusk"
            i == 0 && demo == Demo.NIGHT -> "night"
            i == 0 && demo != Demo.AUTO -> "day"
            else -> SceneParams.light(forecast, time, p)
        }
        return JSONObject()
            .put("light", light)
            .put("rain", p.rain.toDouble()).put("snow", p.snow.toDouble())
            .put("fog", p.fog.toDouble()).put("cloud", p.cloud.toDouble())
            .put("storm", p.storm)
    }

    LaunchedEffect(index, ready) {
        if (ready) webView?.evaluateJavascript("window.applyScene && applyScene(${sceneAt(index)})", null)
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0B0D12))) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    // Without this the page is laid out with zero height and the map draws nothing.
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                            // Request URLs carry the token, so it is cut out of the log.
                            Log.w("Aloft", "3D: " + m.message().replace(Regex("pk\\.[\\w.-]+"), "pk.…").take(300))
                            return true
                        }
                    }
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    setBackgroundColor(0xFF0B0D12.toInt())
                    addJavascriptInterface(FlyoverBridge({ ready = true }, { error = it }), "AloftBridge")
                    val params = JSONObject().put("token", token).put("lat", lat).put("lon", lon).put("scene", sceneAt(0))
                        .put("europe", Imagery.EUROPE.toJson()).put("national", Imagery.national(countryCode)?.toJson())
                    val html = ctx.assets.open("flyover.html").bufferedReader().use { it.readText() }
                        .replace("__PARAMS__", params.toString())
                    loadDataWithBaseURL("https://aloft.local/", html, "text/html", "utf-8", null)
                    webView = this
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        DisposableEffect(Unit) {
            onDispose { webView?.destroy() }
        }

        if (!ready && error == null) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Color.White)
                Spacer(Modifier.height(14.dp))
                Text(stringResource(R.string.flyover_loading, name), style = TextStyle(color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp))
            }
        }
        error?.let { e ->
            Text(
                stringResource(if (e.contains("401") || e.contains("403")) R.string.flyover_bad_token else R.string.flyover_error),
                style = TextStyle(color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center),
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
            )
        }

        IconButton(
            onClick = onClose,
            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(12.dp).size(56.dp)
                .clip(CircleShape).background(Color(0x8C12151C)),
        ) { Icon(Icons.Filled.Close, stringResource(R.string.close), tint = Color.White) }

        if (ready && hours.size > 1) {
            val zone = Format.zone(forecast.timezone)
            val hour = hours[index]
            val temp = if (index == 0) forecast.current.temp else hour.temp
            val sky = if (index == 0) demo.sky ?: forecast.current.sky else hour.sky
            val day = if (index == 0) demo.day ?: forecast.current.isDay else hour.isDay
            // The panel takes the colour of the weather under the slider.
            AloftTheme(Mood.of(sky, day)) {
                val colors = MaterialTheme.colorScheme
                Surface(
                    shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerHigh,
                    modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(12.dp).widthIn(max = 560.dp).fillMaxWidth(),
                ) {
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WeatherBadge(sky, day, 68.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (index == 0) stringResource(R.string.now)
                                    else "${Format.weekday(hour.time, zone)}, ${Format.hour(hour.time, zone)}",
                                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    stringResource(Format.skyLabel(sky)), maxLines = 1,
                                    style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant,
                                )
                            }
                            Text(Format.temp(temp), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(8.dp))
                        Slider(position, { position = it }, valueRange = 0f..(hours.size - 1).toFloat())
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            listOf(0, 6, 12, 18, 24).filter { it < hours.size }.forEach { i ->
                                Text(
                                    if (i == 0) stringResource(R.string.now) else Format.hour(hours[i].time, zone),
                                    style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
