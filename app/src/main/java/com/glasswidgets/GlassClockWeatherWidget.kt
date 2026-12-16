package com.glasswidgets

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Glass clock and weather: a big centred time with the date and the temperature
 * on one line underneath. Uses the same glass card as every other widget, so the
 * opacity follows the Frosted / Smoked / Clear style. Tap it to choose a city.
 */
class GlassClockWeatherWidget : DailyWidget() {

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
        fun create(context: Context, preview: Boolean = false): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_glass_clock_weather)
            Glass.applyCard(context, views, R.id.widget_root)
            views.setTextViewText(R.id.cw_weather, weatherLine(context, preview))
            val setup = Intent(context, WeatherSetupActivity::class.java)
            views.setOnClickPendingIntent(R.id.widget_root, Glass.activity(context, setup, 3))
            return views
        }

        /** "☀️ 32°C", or a short hint while there is no city or no data yet. */
        fun weatherLine(context: Context, preview: Boolean): String {
            val snapshot = WeatherRepository.cached(context)
                ?: if (preview) WeatherRepository.Snapshot(32, 34, 33, 26, 0, 60, 10) else null
            if (snapshot == null) {
                return if (WeatherRepository.savedPlace(context) == null) "Tap to choose a city" else "Updating…"
            }
            val temp = WeatherRepository.temperature(context, snapshot.temp)
            return "${WeatherRepository.symbolFor(snapshot.code)} $temp${WeatherRepository.unitLabel(context)}"
        }
    }
}
