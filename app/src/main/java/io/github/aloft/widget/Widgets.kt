package io.github.aloft.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.graphics.shapes.toPath
import io.github.aloft.MainActivity
import io.github.aloft.R
import io.github.aloft.data.Repository
import io.github.aloft.data.Sky
import io.github.aloft.data.Snapshot
import io.github.aloft.scene.SceneParams
import io.github.aloft.ui.Format
import io.github.aloft.ui.Mood
import io.github.aloft.ui.Palette
import io.github.aloft.ui.WeatherGlyph
import io.github.aloft.ui.weatherShape
import kotlin.math.roundToInt
import kotlin.math.sqrt

object Widgets {
    suspend fun updateAll(context: Context) {
        runCatching {
            NowWidget().updateAll(context)
            SceneWidget().updateAll(context)
            RainWidget().updateAll(context)
        }
    }

    fun snapshot(context: Context): Snapshot? = Repository.get(context).snapshot.value
}

private val White = ColorProvider(Color.White)
private val WhiteSoft = ColorProvider(Color.White.copy(alpha = 0.72f))

/** Pixel-style circle: one colour for the weather, the glyph and the temperature. */
class NowWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = Widgets.snapshot(context)
        provideContent { NowContent(snap) }
    }

    @Composable
    private fun NowContent(snap: Snapshot?) {
        val ctx = LocalContext.current
        val size = LocalSize.current
        val side = minOf(size.width, size.height)
        val c = snap?.forecast?.current
        val sky = c?.sky ?: Sky.CLOUDY
        val day = c?.isDay ?: true
        val dark = isDark(ctx) || !day
        val scheme = Palette.scheme(Mood.of(sky, day), dark)
        val fg = scheme.onPrimaryContainer
        val px = (side.value * ctx.resources.displayMetrics.density).roundToInt().coerceIn(120, 640)
        val shape = remember(sky, day, dark, px) { shapeBitmap(sky, day, px, scheme.primaryContainer.toArgb()) }
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                GlanceModifier.size(side).background(ImageProvider(shape))
                    .clickable(actionStartActivity<MainActivity>()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (c == null) {
                    Text(ctx.getString(R.string.app_name), style = TextStyle(color = ColorProvider(fg)))
                } else {
                    Image(
                        ImageProvider(WeatherGlyph.bitmap(c.sky, c.isDay, 96, onLight = !dark)),
                        contentDescription = null,
                        modifier = GlanceModifier.size(side * 0.26f),
                    )
                    Text(
                        Format.temp(c.temp),
                        style = TextStyle(color = ColorProvider(fg), fontSize = (side.value * 0.28f).sp, fontWeight = FontWeight.Bold),
                    )
                    Text(
                        snap.place?.name ?: "",
                        style = TextStyle(color = ColorProvider(fg.copy(alpha = 0.75f)), fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** HyperOS-style 4×2: the photo of the town graded to the weather, with the next hours. */
class SceneWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = Widgets.snapshot(context)
        provideContent { SceneContent(snap) }
    }

    @Composable
    private fun SceneContent(snap: Snapshot?) {
        val ctx = LocalContext.current
        val size = LocalSize.current
        val f = snap?.forecast
        val art = remember(snap, size) { sceneArt(snap, size, ctx.resources.displayMetrics.density) }
        Box(
            GlanceModifier.fillMaxSize().cornerRadius(36.dp).background(Color(0xFF1E2330))
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            if (art != null) {
                Image(ImageProvider(art), null, GlanceModifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            if (f == null) {
                Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(ctx.getString(R.string.app_name), style = TextStyle(color = White))
                }
                return@Box
            }
            val zone = Format.zone(f.timezone)
            val now = System.currentTimeMillis() / 1000
            Column(GlanceModifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Column(GlanceModifier.defaultWeight()) {
                        Text(
                            snap.place?.name ?: "",
                            style = TextStyle(color = White, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                            maxLines = 1,
                        )
                        Text(
                            Format.temp(f.current.temp),
                            style = TextStyle(color = White, fontSize = 44.sp, fontWeight = FontWeight.Medium),
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Image(ImageProvider(WeatherGlyph.bitmap(f.current.sky, f.current.isDay, 96)), null, GlanceModifier.size(34.dp))
                        Text(ctx.getString(Format.skyLabel(f.current.sky)), style = TextStyle(color = WhiteSoft, fontSize = 12.sp), maxLines = 1)
                        f.today?.let {
                            Text("${Format.temp(it.max)} / ${Format.temp(it.min)}", style = TextStyle(color = WhiteSoft, fontSize = 12.sp))
                        }
                    }
                }
                Spacer(GlanceModifier.defaultWeight())
                if (size.height >= 150.dp) {
                    Row(GlanceModifier.fillMaxWidth()) {
                        f.upcoming(now, 6).forEachIndexed { i, h ->
                            Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    if (i == 0) ctx.getString(R.string.now) else Format.hourShort(h.time, zone),
                                    style = TextStyle(color = WhiteSoft, fontSize = 11.sp),
                                )
                                Image(ImageProvider(WeatherGlyph.bitmap(h.sky, h.isDay, 64)), null, GlanceModifier.size(20.dp))
                                Text(Format.temp(h.temp), style = TextStyle(color = White, fontSize = 13.sp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Rain in the next hour as bars, in a soft blue tile. */
class RainWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = Widgets.snapshot(context)
        provideContent { RainContent(snap) }
    }

    @Composable
    private fun RainContent(snap: Snapshot?) {
        val ctx = LocalContext.current
        val size = LocalSize.current
        val scheme = Palette.scheme(Mood.RAIN, isDark(ctx))
        val ink = scheme.onPrimaryContainer
        val n = snap?.forecast?.nowcast
        val now = System.currentTimeMillis() / 1000
        val starts = n?.rainStartsIn(now)
        val stops = n?.rainStopsIn(now)
        val minutes = { s: Long -> ((s + 59) / 60).toInt().coerceAtLeast(1) }
        val headline = when {
            n == null -> ctx.getString(R.string.app_name)
            stops != null -> ctx.getString(R.string.rain_stops_in, minutes(stops))
            starts == 0L -> ctx.getString(R.string.rain_now)
            starts != null -> ctx.getString(R.string.rain_in, minutes(starts))
            else -> ctx.getString(R.string.dry_3h)
        }
        val density = ctx.resources.displayMetrics.density
        val bars = n?.let { rainBars(it.mm, (size.width.value - 32) * density, 40 * density, ink.toArgb()) }
        Column(
            GlanceModifier.fillMaxSize().cornerRadius(36.dp).background(scheme.primaryContainer).padding(18.dp)
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            Text(headline, style = TextStyle(color = ColorProvider(ink), fontSize = 15.sp, fontWeight = FontWeight.Medium), maxLines = 2)
            Spacer(GlanceModifier.defaultWeight())
            if (bars != null) Image(ImageProvider(bars), null, GlanceModifier.fillMaxWidth().height(40.dp))
            Spacer(GlanceModifier.height(6.dp))
            Text(
                n?.let { "%.1f ".format(it.total) + ctx.getString(R.string.mm_3h) } ?: "",
                style = TextStyle(color = ColorProvider(ink.copy(alpha = 0.7f)), fontSize = 12.sp),
            )
        }
    }
}

class NowWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowWidget()
}

class SceneWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SceneWidget()
}

class RainWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RainWidget()
}

private fun isDark(ctx: Context): Boolean =
    ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

/** The weather's Material shape as a filled bitmap: widgets cannot clip to a custom outline. */
private fun shapeBitmap(sky: Sky, day: Boolean, px: Int, color: Int): Bitmap {
    val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val path = weatherShape(sky, day).normalized().toPath()
    path.transform(Matrix().apply { setScale(px.toFloat(), px.toFloat()) })
    Canvas(out).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    return out
}
/**
 * The town photo, cropped to the widget and graded on the CPU to roughly match the weather
 * (darker and cooler at night, greyer when overcast), with a shade for legible text.
 */
private fun sceneArt(snap: Snapshot?, size: DpSize, density: Float): Bitmap? {
    val file = snap?.place?.photo ?: return null
    val w = (size.width.value * density).roundToInt().coerceIn(200, 900)
    val h = (size.height.value * density).roundToInt().coerceIn(120, 600)
    val src = runCatching {
        BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = 2 })
    }.getOrNull() ?: return null
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val scale = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
    val dw = src.width * scale
    val dh = src.height * scale
    val p = SceneParams.from(snap.forecast, System.currentTimeMillis() / 1000)
    val matrix = ColorMatrix().apply {
        setSaturation(1f - 0.45f * p.cloud - 0.4f * p.night)
        val dim = 1f - 0.2f * p.cloud - 0.6f * p.night
        postConcat(ColorMatrix(floatArrayOf(
            dim * (1f + 0.1f * p.golden), 0f, 0f, 0f, 0f,
            0f, dim, 0f, 0f, 0f,
            0f, 0f, dim * (1f + 0.25f * p.night - 0.15f * p.golden), 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )))
    }
    canvas.drawBitmap(
        src, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2),
        Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(matrix) },
    )
    src.recycle()
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
        shader = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(0x66000000, 0x11000000, 0x99000000.toInt()), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
    })
    return out
}

private fun rainBars(mm: List<Double>, width: Float, height: Float, ink: Int): Bitmap? {
    if (width <= 0 || mm.isEmpty()) return null
    val bmp = Bitmap.createBitmap(width.roundToInt().coerceAtLeast(1), height.roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val gap = height * 0.1f
    val bw = (width - gap * (mm.size - 1)) / mm.size
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    mm.forEachIndexed { i, v ->
        val bh = if (v < 0.05) height * 0.08f else (sqrt((v / 2.0).coerceAtMost(1.0)).toFloat() * height).coerceAtLeast(height * 0.15f)
        paint.color = ink
        paint.alpha = if (v < 0.05) 70 else 255
        val x = i * (bw + gap)
        c.drawRoundRect(RectF(x, height - bh, x + bw, height), bw / 2, bw / 2, paint)
    }
    return bmp
}
