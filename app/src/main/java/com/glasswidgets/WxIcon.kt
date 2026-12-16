package com.glasswidgets

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF

/**
 * Plain white weather icons for the clock widgets, drawn with a canvas so they match
 * the white-on-black look instead of coloured emoji. Each icon is 96 x 96 px.
 */
object WxIcon {

    private const val S = 96

    fun bitmap(code: Int, night: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
        }
        when (code) {
            0 -> if (night) moon(c, fill, 48f, 48f, 1f) else sun(c, fill, line, 48f, 48f, 1f)
            1, 2 -> {
                if (night) moon(c, fill, 38f, 38f, 0.8f) else sun(c, fill, line, 38f, 38f, 0.75f)
                cloud(c, fill, 54f, 62f, 0.78f, gap = true)
            }
            45, 48 -> {
                cloud(c, fill, 48f, 40f, 0.9f)
                c.drawLine(24f, 74f, 72f, 74f, line)
                c.drawLine(32f, 86f, 80f, 86f, line)
            }
            in 51..67, in 80..82 -> {
                cloud(c, fill, 48f, 38f, 0.9f)
                for (x in intArrayOf(32, 48, 64)) c.drawLine(x + 4f, 66f, x - 3f, 84f, line)
            }
            in 71..77, 85, 86 -> {
                cloud(c, fill, 48f, 38f, 0.9f)
                for (x in intArrayOf(32, 48, 64)) c.drawCircle(x.toFloat(), 76f, 4.5f, fill)
                c.drawCircle(40f, 88f, 4.5f, fill)
                c.drawCircle(56f, 88f, 4.5f, fill)
            }
            in 95..99 -> {
                cloud(c, fill, 48f, 36f, 0.9f)
                val bolt = Path().apply {
                    moveTo(52f, 60f); lineTo(38f, 78f); lineTo(48f, 78f)
                    lineTo(42f, 92f); lineTo(62f, 72f); lineTo(51f, 72f); close()
                }
                c.drawPath(bolt, fill)
            }
            else -> cloud(c, fill, 48f, 50f, 1f)
        }
        return bmp
    }

    private fun sun(c: Canvas, fill: Paint, line: Paint, cx: Float, cy: Float, k: Float) {
        c.drawCircle(cx, cy, 15f * k, fill)
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val r0 = 23f * k
            val r1 = 33f * k
            c.drawLine(
                cx + (r0 * Math.cos(a)).toFloat(), cy + (r0 * Math.sin(a)).toFloat(),
                cx + (r1 * Math.cos(a)).toFloat(), cy + (r1 * Math.sin(a)).toFloat(), line
            )
        }
    }

    /** A crescent: a white disc with a second disc cut out of it. */
    private fun moon(c: Canvas, fill: Paint, cx: Float, cy: Float, k: Float) {
        val layer = c.saveLayer(null, null)
        c.drawCircle(cx, cy, 28f * k, fill)
        val cut = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        c.drawCircle(cx + 13f * k, cy - 9f * k, 24f * k, cut)
        c.restoreToCount(layer)
    }

    /** A cloud built from three circles and a flat base. [gap] cuts a halo out of what is behind. */
    private fun cloud(c: Canvas, fill: Paint, cx: Float, cy: Float, k: Float, gap: Boolean = false) {
        fun shape(canvas: Canvas, paint: Paint, grow: Float) {
            canvas.drawCircle(cx - 16f * k, cy + 6f * k, (14f * k) + grow, paint)
            canvas.drawCircle(cx + 2f * k, cy - 4f * k, (19f * k) + grow, paint)
            canvas.drawCircle(cx + 20f * k, cy + 6f * k, (13f * k) + grow, paint)
            canvas.drawRoundRect(
                RectF(cx - 30f * k - grow, cy + 4f * k - grow, cx + 33f * k + grow, cy + 20f * k + grow),
                14f * k, 14f * k, paint
            )
        }
        if (gap) {
            val cut = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }
            shape(c, cut, 5f)
        }
        shape(c, fill, 0f)
    }
}
