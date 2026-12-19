package com.glasswidgets

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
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

    override fun build(context: Context, appWidgetId: Int): RemoteViews {
        val views = create(context)
        val scale = Glass.sizeScale(context, appWidgetId, 250f, 110f)
        views.setTextViewTextSize(R.id.sc_time, android.util.TypedValue.COMPLEX_UNIT_SP, 54f * scale)
        views.setTextViewTextSize(R.id.sc_date, android.util.TypedValue.COMPLEX_UNIT_SP, 14f * scale)
        views.setTextViewTextSize(R.id.sc_weather, android.util.TypedValue.COMPLEX_UNIT_SP, 15f * scale)
        return views
    }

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
         * A half-circle with the sunset time and a small sunset mark inside it. The sun is a white
         * dot with a soft glow. The part it has already travelled is faint; the part still ahead is
         * bright next to the sun and fades towards the sunset end. Before sunrise and after sunset
         * the whole arc is dimmed. With no sun times (no city yet) only the empty track is drawn,
         * with no dot and no text.
         */
        private fun arc(rawFraction: Float?, sunset: String?): Bitmap {
            val w = 320
            val h = 190
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val stroke = 22f
            val radius = 132f
            val cx = w / 2f
            val cy = 152f
            val box = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
            }
            paint.color = 0x2BFFFFFF
            canvas.drawArc(box, 180f, 180f, false, paint)

            if (rawFraction != null) {
                val daylight = rawFraction in 0f..1f
                val fraction = rawFraction.coerceIn(0f, 1f)
                // A sweep gradient starts at 3 o'clock and runs clockwise; the arc's left end is
                // at 0.5 and its right end at 1.0.
                val at = 0.5f + 0.5f * fraction
                val travelled = if (daylight) 0x55FFFFFF else 0x59FFFFFF
                val bright = if (daylight) 0xEBFFFFFF.toInt() else 0x59FFFFFF
                val faint = 0x38FFFFFF
                paint.shader = SweepGradient(
                    cx, cy,
                    intArrayOf(travelled, travelled, bright, faint),
                    floatArrayOf(0f, at, at, 1f)
                )
                canvas.drawArc(box, 180f, 180f, false, paint)
                paint.shader = null

                val angle = Math.toRadians(180.0 + 180.0 * fraction)
                val sx = (cx + radius * Math.cos(angle)).toFloat()
                val sy = (cy + radius * Math.sin(angle)).toFloat()
                val dot = Paint(Paint.ANTI_ALIAS_FLAG)
                if (daylight) {
                    dot.shader = RadialGradient(
                        sx, sy, 38f, intArrayOf(0x59FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(sx, sy, 38f, dot)
                    dot.shader = null
                }
                dot.color = if (daylight) 0xFFFFFFFF.toInt() else 0xB3FFFFFF.toInt()
                canvas.drawCircle(sx, sy, 13f, dot)
                dot.color = 0xFFC9C9D0.toInt()
                canvas.drawCircle(sx, sy, 6f, dot)
            }

            if (sunset != null) {
                val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xE0FFFFFF.toInt()
                    textSize = 34f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                }
                val markW = 34f
                val gap = 10f
                val total = markW + gap + text.measureText(sunset)
                val left = cx - total / 2f
                val base = cy - 14f
                // Sunset mark: a half sun with three short rays on a horizon line.
                val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xE0FFFFFF.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = 3.5f
                    strokeCap = Paint.Cap.ROUND
                }
                val mx = left + markW / 2f
                val horizon = base - 2f
                canvas.drawLine(left, horizon, left + markW, horizon, mark)
                canvas.drawArc(RectF(mx - 10f, horizon - 20f, mx + 10f, horizon), 180f, 180f, false, mark)
                canvas.drawLine(mx, horizon - 28f, mx, horizon - 24f, mark)
                canvas.drawLine(mx - 17f, horizon - 15f, mx - 13f, horizon - 13f, mark)
                canvas.drawLine(mx + 17f, horizon - 15f, mx + 13f, horizon - 13f, mark)
                canvas.drawText(sunset, left + markW + gap, base, text)
            }
            return bmp
        }
    }
}
