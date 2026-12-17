package com.glasswidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * Draws the whole lock screen: background, the tall see-through clock, mountains in front of it,
 * the date and the weather. Used by the wallpaper and by the live preview in the app, so both always
 * look the same. Everything is sized from the width and height, nothing is fixed in pixels.
 */
class LockRenderer(private val context: Context) {

    /** Weather as it is drawn: already converted to the chosen unit. */
    data class Weather(val code: Int, val night: Boolean, val temp: String, val label: String, val range: String)

    // ---- Paints (created once) -------------------------------------------------------------------
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyphStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.BUTT
    }
    private val glyphFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xEDFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val tempPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xF2FFFFFF.toInt()
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val rangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x8CFFFFFF.toInt()
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val iconCache = HashMap<Int, Bitmap>()

    // ---- Scene cache (built when the size changes) ---------------------------------------------
    private class Ridge(
        val body: Path,
        val line: Path,
        val top: Float,
        val bottom: Float,
        val colTop: Int,
        val colBottom: Int,
        val rim: Int
    )

    private var sceneW = 0
    private var sceneH = 0
    private var ridges: List<Ridge> = emptyList()

    private fun ensureScene(w: Int, h: Int) {
        if (w == sceneW && h == sceneH) return
        sceneW = w
        sceneH = h
        val hf = h.toFloat()
        ridges = listOf(
            buildRidge(w, h, 27, .53f * hf, .14f * hf, .6f, 0xFF2E3E50.toInt(), 0xFF0A1019.toInt(), 0x33C8D7E6),
            buildRidge(w, h, 8, .64f * hf, .12f * hf, .6f, 0xFF141E2B.toInt(), 0xFF05080F.toInt(), 0x1AAABED2),
            buildRidge(w, h, 60, .75f * hf, .10f * hf, .6f, 0xFF070B12.toInt(), 0xFF020306.toInt(), 0)
        )
    }

    /** A jagged ridge line from midpoint displacement with a fixed seed, so the scene never changes. */
    private fun buildRidge(
        w: Int, h: Int, seed: Int, baseY: Float, amp: Float, rough: Float,
        colTop: Int, colBottom: Int, rim: Int
    ): Ridge {
        val n = 33
        val hs = FloatArray(n)
        var state = seed
        fun next(): Float {
            state = state * 1664525 + 1013904223
            return ((state ushr 8) and 0xFFFFFF) / 16777216f
        }
        hs[0] = (next() - .5f) * 1.4f
        hs[n - 1] = (next() - .5f) * 1.4f
        var step = n - 1
        var a = 1f
        while (step > 1) {
            val half = step / 2
            var i = half
            while (i < n - 1) {
                hs[i] = (hs[i - half] + hs[i + half]) / 2f + (next() - .5f) * 2f * a
                i += step
            }
            a *= rough
            step = half
        }
        val wf = w.toFloat()
        val line = Path()
        var top = Float.MAX_VALUE
        val xs = FloatArray(n)
        val ys = FloatArray(n)
        for (i in 0 until n) {
            xs[i] = -0.05f * wf + (i / (n - 1).toFloat()) * 1.1f * wf
            ys[i] = baseY - amp * (1f - min(1f, abs(hs[i])))
            top = min(top, ys[i])
            if (i == 0) line.moveTo(xs[i], ys[i]) else line.lineTo(xs[i], ys[i])
        }
        val body = Path()
        body.moveTo(xs[0], h.toFloat())
        for (i in 0 until n) body.lineTo(xs[i], ys[i])
        body.lineTo(xs[n - 1], h.toFloat())
        body.close()
        return Ridge(body, line, top, baseY + amp * .9f, colTop, colBottom, rim)
    }

    // ---- Drawing ----------------------------------------------------------------------------------

    fun draw(
        canvas: Canvas,
        w: Int,
        h: Int,
        config: LockPrefs.Config,
        now: Calendar,
        weather: Weather?,
        photo: Bitmap?
    ) {
        if (w <= 0 || h <= 0) return
        val wf = w.toFloat()
        val hf = h.toFloat()

        // 1. Background behind the clock
        val usePhoto = config.background == LockPrefs.BG_PHOTO && photo != null
        val useMountains = config.background == LockPrefs.BG_MOUNTAINS ||
            (config.background == LockPrefs.BG_PHOTO && photo == null)
        when {
            usePhoto -> drawPhoto(canvas, photo!!, w, h)
            useMountains -> drawSky(canvas, w, h)
            else -> canvas.drawColor(Color.BLACK)
        }

        // 2. The clock sits between the sky and the mountains
        val top = (0.03f + config.position / 100f * 0.27f) * hf
        val text = LockPrefs.timeText(context, config, now)
        drawClock(canvas, wf, hf, top, text, config)

        // 3. Mountains in front of the clock
        if (useMountains) {
            ensureScene(w, h)
            drawRidges(canvas, w, h)
        }

        // 4. Date and weather
        if (config.showDate) {
            val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMM")
            val date = SimpleDateFormat(pattern, Locale.getDefault()).format(now.time)
            datePaint.textSize = 0.0537f * wf
            canvas.drawText(date, wf / 2f, top - 0.02f * hf, datePaint)
        }
        if (config.showWeather && weather != null) drawWeather(canvas, wf, hf, weather)
    }

    private fun drawClock(canvas: Canvas, w: Float, h: Float, top: Float, text: String, config: LockPrefs.Config) {
        val units = LockGlyphs.width(text)
        if (units <= 0f) return
        var clockHeight = 0.377f * h * config.size
        val maxWidth = w * 0.89f
        if (units / LockGlyphs.HEIGHT * clockHeight > maxWidth) {
            clockHeight = maxWidth / (units / LockGlyphs.HEIGHT)
        }
        val s = clockHeight / LockGlyphs.HEIGHT
        var x = (w - units * s) / 2f

        // Draw all strokes fully opaque in a layer first, then set the opacity of the whole layer at once.
        // That keeps the overlapping parts (the waist of an 8, for example) from showing as brighter spots.
        val pad = 4f
        val layer = canvas.saveLayer(0f, top - pad, w, top + clockHeight + pad, null)
        glyphStroke.strokeWidth = LockGlyphs.STROKE
        var previousWasDigit = false
        for (ch in text) {
            if (ch == ':') {
                val r = LockGlyphs.DOT_R * s
                canvas.drawCircle(x + LockGlyphs.DOT_X * s, top + LockGlyphs.DOT_TOP_Y * s, r, glyphFill)
                canvas.drawCircle(x + LockGlyphs.DOT_X * s, top + LockGlyphs.DOT_BOTTOM_Y * s, r, glyphFill)
                x += LockGlyphs.COLON * s
                previousWasDigit = false
            } else {
                if (previousWasDigit) x += LockGlyphs.GAP * s
                val path = LockGlyphs.path(ch)
                if (path != null) {
                    canvas.save()
                    canvas.translate(x, top)
                    canvas.scale(s, s)
                    canvas.drawPath(path, glyphStroke)
                    canvas.restore()
                }
                x += LockGlyphs.CELL * s
                previousWasDigit = true
            }
        }
        // Opacity measured from the reference: about 30% at the top, 36% in the middle, 50% at the bottom.
        val a0 = alpha(0.30f * config.opacity)
        val a1 = alpha(0.355f * config.opacity)
        val a2 = alpha(0.50f * config.opacity)
        maskPaint.shader = LinearGradient(
            0f, top, 0f, top + clockHeight,
            intArrayOf(Color.argb(a0, 0, 0, 0), Color.argb(a1, 0, 0, 0), Color.argb(a2, 0, 0, 0)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, top - pad, w, top + clockHeight + pad, maskPaint)
        maskPaint.shader = null
        canvas.restoreToCount(layer)
    }

    private fun alpha(value: Float): Int = (value.coerceIn(0f, 1f) * 255f + 0.5f).toInt()

    private fun drawSky(canvas: Canvas, w: Int, h: Int) {
        val wf = w.toFloat()
        val hf = h.toFloat()
        fill.shader = LinearGradient(
            0f, 0f, 0f, hf,
            intArrayOf(
                0xFF02060F.toInt(), 0xFF090D18.toInt(), 0xFF111D29.toInt(), 0xFF27343E.toInt(),
                0xFF38424B.toInt(), 0xFF5E6A6E.toInt(), 0xFF2A3640.toInt(), 0xFF05080F.toInt()
            ),
            floatArrayOf(0f, .17f, .23f, .29f, .35f, .42f, .5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, wf, hf, fill)

        // Soft cloud streaks: squashed round gradients
        val clouds = arrayOf(
            floatArrayOf(.30f, .17f, .55f, .026f, .16f),
            floatArrayOf(.70f, .23f, .60f, .030f, .14f),
            floatArrayOf(.45f, .30f, .70f, .034f, .12f),
            floatArrayOf(.20f, .13f, .40f, .020f, .10f),
            floatArrayOf(.80f, .34f, .50f, .030f, .10f)
        )
        for (c in clouds) {
            val r = c[2] * wf / 1.2f
            val squash = c[3] / c[2] * wf / hf
            canvas.save()
            canvas.translate(c[0] * wf, c[1] * hf)
            canvas.scale(1f, squash)
            fill.shader = RadialGradient(
                0f, 0f, r,
                Color.argb(alpha(c[4]), 120, 135, 150), Color.argb(0, 120, 135, 150),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(0f, 0f, r, fill)
            canvas.restore()
        }

        // Light on the horizon, behind the valley between the peaks
        canvas.save()
        canvas.translate(.52f * wf, .425f * hf)
        canvas.scale(1f, .55f)
        fill.shader = RadialGradient(
            0f, 0f, .52f * wf,
            intArrayOf(0xD9CDD4C8.toInt(), 0x5996A2A0, 0x00788C8C),
            floatArrayOf(0f, .45f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, .52f * wf, fill)
        canvas.restore()
        fill.shader = null
    }

    private fun drawRidges(canvas: Canvas, w: Int, h: Int) {
        for (ridge in ridges) {
            fill.shader = LinearGradient(0f, ridge.top, 0f, ridge.bottom, ridge.colTop, ridge.colBottom, Shader.TileMode.CLAMP)
            canvas.drawPath(ridge.body, fill)
            fill.shader = null
            if (ridge.rim != 0) {
                rimPaint.color = ridge.rim
                canvas.drawPath(ridge.line, rimPaint)
            }
        }
        // A thin band of mist between the ridges
        val hf = h.toFloat()
        fill.shader = LinearGradient(
            0f, .60f * hf, 0f, .78f * hf,
            intArrayOf(0x003C4B5A, 0x2E3C4B5A, 0x003C4B5A),
            floatArrayOf(0f, .5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, .60f * hf, w.toFloat(), .78f * hf, fill)
        fill.shader = null
    }

    private fun drawPhoto(canvas: Canvas, photo: Bitmap, w: Int, h: Int) {
        // Centre-crop the picture to the screen
        val scale = maxOf(w / photo.width.toFloat(), h / photo.height.toFloat())
        val cropW = w / scale
        val cropH = h / scale
        val left = (photo.width - cropW) / 2f
        val topEdge = (photo.height - cropH) / 2f
        val src = Rect(left.toInt(), topEdge.toInt(), (left + cropW).toInt(), (topEdge + cropH).toInt())
        canvas.drawBitmap(photo, src, RectF(0f, 0f, w.toFloat(), h.toFloat()), bitmapPaint)
        // A soft dark fade at the top keeps the date readable on bright pictures
        fill.shader = LinearGradient(
            0f, 0f, 0f, .32f * h,
            0x40000000, 0x00000000, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), .32f * h, fill)
        fill.shader = null
    }

    private fun drawWeather(canvas: Canvas, w: Float, h: Float, weather: Weather) {
        val x0 = 0.093f * w
        val row1 = 0.7175f * h
        val row2 = 0.7375f * h
        val row3 = 0.757f * h
        val iconSize = 0.06f * w
        val icon = iconCache.getOrPut(weather.code * 2 + if (weather.night) 1 else 0) {
            WxIcon.bitmap(weather.code, weather.night)
        }
        canvas.drawBitmap(
            icon, null,
            RectF(x0, row1 - iconSize / 2f, x0 + iconSize, row1 + iconSize / 2f),
            bitmapPaint
        )
        tempPaint.textSize = 0.0426f * w
        labelPaint.textSize = 0.037f * w
        rangePaint.textSize = 0.037f * w
        canvas.drawText(weather.temp, x0 + iconSize + 0.018f * w, centred(row1, tempPaint), tempPaint)
        canvas.drawText(weather.label, x0, centred(row2, labelPaint), labelPaint)
        canvas.drawText(weather.range, x0, centred(row3, rangePaint), rangePaint)
    }

    /** The baseline that puts the text's visual centre on [centerY]. */
    private fun centred(centerY: Float, paint: Paint): Float =
        centerY - (paint.ascent() + paint.descent()) / 2f

    companion object {
        /** The weather for the lock screen from the saved snapshot, or null if no city or no data yet. */
        fun currentWeather(context: Context): Weather? {
            val snap = WeatherRepository.cached(context) ?: return null
            val now = Calendar.getInstance()
            val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            val sun = WeatherRepository.sunTimes(context)
            val night = sun != null && (minute < sun.first || minute > sun.second)
            fun t(v: Int) = "${WeatherRepository.temperature(context, v)}°"
            return Weather(
                code = snap.code,
                night = night,
                temp = t(snap.temp),
                label = WeatherRepository.describe(snap.code),
                range = "H:${t(snap.hi)} L:${t(snap.lo)}"
            )
        }
    }
}
