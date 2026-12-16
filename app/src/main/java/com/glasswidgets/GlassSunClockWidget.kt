package com.glasswidgets

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.format.DateFormat
import android.widget.RemoteViews
import java.util.Calendar

/**
 * Sun Clock: time, date, weather icon and temperature, plus a small arc that shows where
 * the sun is between sunrise and sunset, with the sunset time inside it.
 * It uses the near-black liquid glass card (glass_liquid_dark). The arc moves each time the
 * weather refreshes (every 15 minutes), so it costs no extra battery.
 */
class GlassSunClockWidget : DailyWidget() {

    override fun build(context: Context, appWidgetId: Int): RemoteViews = create(context)

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshWorker.schedule(context)
        RefreshWorker.refreshNow(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        RefreshWorker.cancelIfUnused(context)
    }

    companion object {
        // Sample sun times for the in-app preview: 06:30 and 18:15.
        private const val SAMPLE_RISE = 6 * 60 + 30
        private const val SAMPLE_SET = 18 * 60 + 15

        fun create(context: Context, preview: Boolean = false): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_glass_sun_clock)
            views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.glass_liquid_dark)
            GlassClockWeatherWidget.bindWeather(context, views, R.id.sc_icon, R.id.sc_weather, preview)

            val sun = WeatherRepository.sunTimes(context)
                ?: if (preview) SAMPLE_RISE to SAMPLE_SET else null
            val now = Calendar.getInstance()
            val minuteNow = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            val fraction = when {
                sun == null -> null
                preview -> 0.62f
                else -> (minuteNow - sun.first).toFloat() / (sun.second - sun.first)
            }
            val sunsetText = sun?.let { clockText(context, it.second) }
            views.setImageViewBitmap(R.id.sc_arc, arc(fraction, sunsetText))
            views.setContentDescription(
                R.id.sc_arc,
                if (sunsetText == null) "Sun position unavailable until a city is chosen"
                else "Sunset at $sunsetText"
            )

            val setup = Intent(context, WeatherSetupActivity::class.java)
            views.setOnClickPendingIntent(R.id.widget_root, Glass.activity(context, setup, 3))
            return views
        }

        private fun clockText(context: Context, minutes: Int): String {
            val h = minutes / 60
            val m = minutes % 60
            return if (DateFormat.is24HourFormat(context)) {
                "%02d:%02d".format(h, m)
            } else {
                "%d:%02d".format(if (h % 12 == 0) 12 else h % 12, m)
            }
        }

        /**
         * A half-circle with the sunset time and a small sunset mark inside it. The stretch the
         * sun has already travelled fades in from the left, and a white dot with a soft glow marks
         * where it is now. Before sunrise the dot rests at the left end, after sunset at the right
         * end, and the travelled part is dimmed. With no sun times (no city yet) only the empty
         * track is drawn, with no dot.
         */
        private fun arc(rawFraction: Float?, sunset: String?): Bitmap {
            val w = 300
            val h = 160
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val stroke = 9f
            val radius = 112f
            val cx = w / 2f
            val cy = 128f
            val box = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
            }
            paint.color = 0x2EFFFFFF
            canvas.drawArc(box, 180f, 180f, false, paint)

            if (rawFraction != null) {
                val daylight = rawFraction in 0f..1f
                val fraction = rawFraction.coerceIn(0f, 1f)
                val dim = if (daylight) 1f else 0.5f
                // Travelled part: 36 short pieces that get brighter towards the sun.
                val pieces = 36
                val sweep = 180f * fraction
                for (i in 0 until pieces) {
                    val start = sweep * i / pieces
                    val alpha = (255 * dim * (0.15f + 0.85f * (i + 1f) / pieces)).toInt()
                    paint.color = (alpha shl 24) or 0xFFFFFF
                    canvas.drawArc(box, 180f + start, sweep / pieces + 0.8f, false, paint)
                }
                val angle = Math.toRadians(180.0 + 180.0 * fraction)
                val sx = (cx + radius * Math.cos(angle)).toFloat()
                val sy = (cy + radius * Math.sin(angle)).toFloat()
                val dot = Paint(Paint.ANTI_ALIAS_FLAG)
                if (daylight) {
                    dot.shader = RadialGradient(
                        sx, sy, 30f, intArrayOf(0x66FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(sx, sy, 30f, dot)
                    dot.shader = null
                }
                dot.color = if (daylight) 0xFFFFFFFF.toInt() else 0xB3FFFFFF.toInt()
                canvas.drawCircle(sx, sy, 11f, dot)
                dot.style = Paint.Style.STROKE
                dot.strokeWidth = 3f
                dot.color = 0x66000000
                canvas.drawCircle(sx, sy, 11f, dot)
            }

            if (sunset != null) {
                val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xE6FFFFFF.toInt()
                    textSize = 32f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                }
                val markW = 30f
                val gap = 10f
                val total = markW + gap + text.measureText(sunset)
                val left = cx - total / 2f
                val base = cy - 2f
                // Sunset mark: a half sun on a horizon line.
                val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xE6FFFFFF.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 3.5f
                    strokeCap = Paint.Cap.ROUND
                }
                val mx = left + markW / 2f
                val horizon = base - 3f
                canvas.drawLine(left, horizon, left + markW, horizon, mark)
                val half = Path().apply {
                    addArc(RectF(mx - 9f, horizon - 18f, mx + 9f, horizon), 180f, 180f)
                }
                canvas.drawPath(half, mark)
                canvas.drawLine(mx, horizon - 25f, mx, horizon - 22f, mark)
                canvas.drawLine(mx - 15f, horizon - 14f, mx - 12f, horizon - 12f, mark)
                canvas.drawLine(mx + 15f, horizon - 14f, mx + 12f, horizon - 12f, mark)
                canvas.drawText(sunset, left + markW + gap, base, text)
            }
            return bmp
        }
    }
}
