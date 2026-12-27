package io.github.aloft.scene

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.ImageDecoder
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.aloft.data.Look
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.withFrameNanos
import java.io.File
import kotlin.math.exp
import kotlin.random.Random

/**
 * Living picture of the place. Runs only while the screen is resumed; draws at the chosen frame
 * rate when something falls (rain, snow) and at half of it when only clouds drift.
 */
@Composable
fun WeatherScene(
    photo: File?,
    params: SceneParams,
    modifier: Modifier = Modifier,
    look: Look = Look(),
    scrim: () -> Float = { 0f },
) {
    val shader = remember {
        runCatching { RuntimeShader(SceneShader.SOURCE) }
            .onFailure { Log.e("Aloft", "Scene shader failed to compile", it) }
            .getOrNull()
    }
    if (shader == null) {
        Box(modifier.background(Brush.verticalGradient(listOf(Color(0xFF4F6E9C), Color(0xFF151A24)))))
        return
    }

    val bitmap by produceState<Bitmap?>(null, photo) {
        value = photo?.let { loadPhoto(it) }
    }
    val input = remember(bitmap) {
        val b = bitmap ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
            it.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
        }
    }
    val brush = remember(shader) { ShaderBrush(shader) }

    // Effects ease in, so a change of weather or a demo switch dissolves instead of jumping.
    val ease = tween<Float>(1400)
    val rain by animateFloatAsState(params.rain, ease, label = "rain")
    val snow by animateFloatAsState(params.snow, ease, label = "snow")
    val fog by animateFloatAsState(params.fog, ease, label = "fog")
    val cloud by animateFloatAsState(params.cloud, ease, label = "cloud")
    val night by animateFloatAsState(params.night, ease, label = "night")
    val golden by animateFloatAsState(params.golden, ease, label = "golden")

    val time = remember { mutableFloatStateOf(0f) }
    val flash = remember { mutableFloatStateOf(0f) }
    val tilt = remember { mutableStateOf(floatArrayOf(0f, 0f)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current

    LaunchedEffect(params.animated, params.storm, look.fps) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val minFrameNs = look.frameNanos(params.animated)
            var last = 0L
            var drawn = 0L
            var clock = time.floatValue
            var nextStrike = clock + 3f
            var strikeAt = -10f
            while (true) {
                withFrameNanos { now ->
                    if (last != 0L) clock += ((now - last) / 1e9f).coerceAtMost(0.1f)
                    last = now
                    // Writing the state is what triggers a redraw, so skipping it caps the frame rate.
                    if (now - drawn < minFrameNs) return@withFrameNanos
                    drawn = now
                    time.floatValue = clock
                    val t = clock
                    if (params.storm) {
                        if (t > nextStrike) {
                            strikeAt = t
                            nextStrike = t + 4f + Random.nextFloat() * 9f
                        }
                        val dt = t - strikeAt
                        // A main flash and a weaker second one, as real lightning flickers.
                        flash.floatValue = (exp(-dt * 9f) + 0.6f * exp(-(dt - 0.18f).coerceAtLeast(0f) * 12f) *
                            (if (dt > 0.18f) 1f else 0f)).toFloat().coerceIn(0f, 1f)
                    } else if (flash.floatValue != 0f) {
                        flash.floatValue = 0f
                    }
                }
            }
        }
    }

    DisposableEffect(lifecycle) {
        val sm = context.getSystemService(SensorManager::class.java)
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val x = (-e.values[0] / 9.81f).coerceIn(-1f, 1f)
                val y = ((e.values[1] - 7f) / 9.81f).coerceIn(-1f, 1f)
                val old = tilt.value
                tilt.value = floatArrayOf(old[0] + (x - old[0]) * 0.08f, old[1] + (y - old[1]) * 0.08f)
            }

            override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm?.unregisterListener(listener) }
    }

    Canvas(modifier) {
        val b = bitmap
        shader.setFloatUniform("iResolution", size.width, size.height)
        shader.setFloatUniform("iTime", time.floatValue)
        shader.setInputShader("photo", input)
        shader.setFloatUniform("iPhoto", (b?.width ?: 1).toFloat(), (b?.height ?: 1).toFloat())
        shader.setFloatUniform("iHasPhoto", if (b != null) 1f else 0f)
        shader.setFloatUniform("iParallax", tilt.value[0], tilt.value[1])
        shader.setFloatUniform("iRain", rain)
        shader.setFloatUniform("iSnow", snow)
        shader.setFloatUniform("iFog", fog)
        shader.setFloatUniform("iCloud", cloud)
        shader.setFloatUniform("iFlash", flash.floatValue)
        shader.setFloatUniform("iNight", night)
        shader.setFloatUniform("iGolden", golden)
        shader.setFloatUniform("iScrim", scrim().coerceIn(0f, 0.8f))
        drawRect(brush)
    }
}

private suspend fun loadPhoto(file: File): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val w = info.size.width
            if (w > 1600) decoder.setTargetSampleSize((w / 1600).coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
        }
    }.onFailure { Log.w("Aloft", "Photo decode failed", it) }.getOrNull()
}
