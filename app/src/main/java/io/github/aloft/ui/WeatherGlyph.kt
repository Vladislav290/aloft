package io.github.aloft.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import io.github.aloft.data.Sky

/**
 * Soft, filled weather glyphs drawn in code, so the app and its widgets share one look and no
 * icon pack is needed. Drawn into a square of side [s].
 */
object WeatherGlyph {
    private const val SUN = 0xFFF6B23C.toInt()
    private const val MOON_ON_DARK = 0xFFE9E4D4.toInt()
    private const val CLOUD_ON_DARK = 0xFFF4F6F9.toInt()
    private const val CLOUD_DARK_ON_DARK = 0xFFB9C0CB.toInt()
    private const val CLOUD_ON_LIGHT = 0xFF8FA6C9.toInt()
    private const val CLOUD_DARK_ON_LIGHT = 0xFF64789B.toInt()
    private const val MOON_ON_LIGHT = 0xFF6F78C4.toInt()
    private const val RAIN = 0xFF5B8DEF.toInt()
    private const val BOLT = 0xFFFFD54A.toInt()

    fun bitmap(sky: Sky, day: Boolean, px: Int, onLight: Boolean = false): Bitmap =
        Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { draw(Canvas(it), sky, day, px.toFloat(), onLight) }

    fun draw(c: Canvas, sky: Sky, day: Boolean, s: Float, onLight: Boolean = false) {
        val cloud = if (onLight) CLOUD_ON_LIGHT else CLOUD_ON_DARK
        val cloudDark = if (onLight) CLOUD_DARK_ON_LIGHT else CLOUD_DARK_ON_DARK
        val moon = if (onLight) MOON_ON_LIGHT else MOON_ON_DARK
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (sky) {
            Sky.CLEAR -> orb(c, p, day, moon, s * 0.5f, s * 0.5f, s * 0.3f)
            Sky.PARTLY -> {
                orb(c, p, day, moon, s * 0.36f, s * 0.36f, s * 0.22f)
                puff(c, p, s, cloud, s * 0.08f)
            }
            Sky.CLOUDY -> {
                puff(c, p, s * 0.8f, cloudDark, -s * 0.02f, -s * 0.08f, s * 0.24f)
                puff(c, p, s, cloud, s * 0.04f)
            }
            Sky.FOG -> {
                puff(c, p, s * 0.9f, cloud, 0f, -s * 0.1f, s * 0.05f)
                p.color = cloudDark
                p.strokeWidth = s * 0.06f
                p.strokeCap = Paint.Cap.ROUND
                c.drawLine(s * 0.2f, s * 0.72f, s * 0.8f, s * 0.72f, p)
                c.drawLine(s * 0.3f, s * 0.84f, s * 0.7f, s * 0.84f, p)
            }
            Sky.DRIZZLE, Sky.RAIN, Sky.HEAVY_RAIN, Sky.FREEZING -> {
                puff(c, p, s, cloud, -s * 0.08f)
                val n = when (sky) { Sky.DRIZZLE -> 2; Sky.HEAVY_RAIN -> 4; else -> 3 }
                drops(c, p, s, n, if (sky == Sky.FREEZING) cloudDark else RAIN)
            }
            Sky.SNOW -> {
                puff(c, p, s, cloud, -s * 0.08f)
                p.color = cloud
                for (i in 0 until 3) c.drawCircle(s * (0.32f + i * 0.18f), s * (0.8f + (i % 2) * 0.07f), s * 0.045f, p)
            }
            Sky.STORM -> {
                puff(c, p, s, cloudDark, -s * 0.1f)
                p.color = BOLT
                c.drawPath(Path().apply {
                    moveTo(s * 0.52f, s * 0.58f)
                    lineTo(s * 0.38f, s * 0.80f)
                    lineTo(s * 0.50f, s * 0.80f)
                    lineTo(s * 0.43f, s * 0.97f)
                    lineTo(s * 0.64f, s * 0.72f)
                    lineTo(s * 0.52f, s * 0.72f)
                    lineTo(s * 0.60f, s * 0.58f)
                    close()
                }, p)
            }
        }
    }

    private fun orb(c: Canvas, p: Paint, day: Boolean, moon: Int, x: Float, y: Float, r: Float) {
        p.color = if (day) SUN else moon
        c.drawCircle(x, y, r, p)
        if (!day) {
            // A crescent: cut a circle out of the moon.
            p.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
            c.drawCircle(x + r * 0.55f, y - r * 0.35f, r * 0.85f, p)
            p.xfermode = null
        }
    }

    /** A cumulus made of three circles on a rounded base, shifted by [dy] (and [dx]). */
    private fun puff(c: Canvas, p: Paint, s: Float, color: Int, dy: Float, dx: Float = 0f, extraY: Float = 0f) {
        p.color = color
        val y = s * 0.62f + dy + extraY
        c.drawRoundRect(RectF(s * 0.16f + dx, y - s * 0.16f, s * 0.86f + dx, y + s * 0.08f), s * 0.12f, s * 0.12f, p)
        c.drawCircle(s * 0.36f + dx, y - s * 0.12f, s * 0.15f, p)
        c.drawCircle(s * 0.56f + dx, y - s * 0.2f, s * 0.2f, p)
        c.drawCircle(s * 0.72f + dx, y - s * 0.08f, s * 0.13f, p)
    }

    private fun drops(c: Canvas, p: Paint, s: Float, n: Int, color: Int) {
        p.color = color
        p.strokeWidth = s * 0.055f
        p.strokeCap = Paint.Cap.ROUND
        val start = 0.5f - (n - 1) * 0.09f
        for (i in 0 until n) {
            val x = s * (start + i * 0.18f)
            c.drawLine(x + s * 0.03f, s * 0.70f, x - s * 0.03f, s * 0.86f, p)
        }
    }
}
