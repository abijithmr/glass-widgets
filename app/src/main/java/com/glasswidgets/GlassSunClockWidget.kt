package com.glasswidgets

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.text.format.DateFormat
import android.widget.RemoteViews
import java.util.Calendar

/**
 * Glass sun clock: time, date and temperature, plus a small arc that shows where
 * the sun is between sunrise and sunset, with the sunset time under it.
 * Same glass card as the other widgets. The arc moves each time the weather
 * refreshes (every 15 minutes), so it costs no extra battery.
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
            Glass.applyCard(context, views, R.id.widget_root)
            views.setTextViewText(
                R.id.sc_weather,
                GlassClockWeatherWidget.weatherLine(context, preview)
            )

            val sun = WeatherRepository.sunTimes(context)
                ?: if (preview) SAMPLE_RISE to SAMPLE_SET else null
            val now = Calendar.getInstance()
            val minuteNow = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            val fraction = if (sun == null) 0f else {
                if (preview) 0.62f else ((minuteNow - sun.first).toFloat() / (sun.second - sun.first))
            }
            views.setImageViewBitmap(R.id.sc_arc, arc(fraction))
            views.setTextViewText(
                R.id.sc_sunset,
                if (sun == null) "" else "↓ " + clockText(context, sun.second)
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
         * A half-circle track. The part the sun has already travelled is bright and a small
         * glowing dot marks where it is. Before sunrise the dot rests at the left end,
         * after sunset at the right end, and the arc is dimmed.
         */
        private fun arc(rawFraction: Float): Bitmap {
            val w = 260
            val h = 150
            val daylight = rawFraction in 0f..1f
            val fraction = rawFraction.coerceIn(0f, 1f)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val stroke = 12f
            val pad = 22f
            val radius = (w - 2 * pad) / 2f
            val cx = w / 2f
            val cy = h - 34f
            val box = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
            }
            paint.color = 0x33FFFFFF
            canvas.drawArc(box, 180f, 180f, false, paint)
            if (fraction > 0f) {
                paint.color = if (daylight) 0xFFFFFFFF.toInt() else 0x80FFFFFF.toInt()
                canvas.drawArc(box, 180f, 180f * fraction, false, paint)
            }
            val angle = Math.toRadians(180.0 + 180.0 * fraction)
            val sx = (cx + radius * Math.cos(angle)).toFloat()
            val sy = (cy + radius * Math.sin(angle)).toFloat()
            val fill = Paint(Paint.ANTI_ALIAS_FLAG)
            if (daylight) {
                fill.shader = RadialGradient(
                    sx, sy, 26f, intArrayOf(0x99FFE9A8.toInt(), 0x00FFE9A8),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawCircle(sx, sy, 26f, fill)
                fill.shader = null
            }
            fill.color = if (daylight) 0xFFFFE9A8.toInt() else 0xB3FFFFFF.toInt()
            canvas.drawCircle(sx, sy, 11f, fill)
            return bmp
        }
    }
}
