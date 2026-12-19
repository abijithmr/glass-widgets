package com.glasswidgets

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.util.Calendar

/**
 * Clock & Weather: a big centred time with the date, a white weather icon and the
 * temperature on one line underneath. It has no card: the text sits directly on the wallpaper
 * (fully transparent, like the reference). Tap it to choose a city.
 */
class GlassClockWeatherWidget : DailyWidget() {

    override fun build(context: Context, appWidgetId: Int): RemoteViews {
        val views = create(context)
        val scale = Glass.sizeScale(context, appWidgetId, 200f, 120f)
        views.setTextViewTextSize(R.id.cw_time, android.util.TypedValue.COMPLEX_UNIT_SP, 68f * scale)
        views.setTextViewTextSize(R.id.cw_date, android.util.TypedValue.COMPLEX_UNIT_SP, 16f * scale)
        views.setTextViewTextSize(R.id.cw_weather, android.util.TypedValue.COMPLEX_UNIT_SP, 16f * scale)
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
        fun create(context: Context, preview: Boolean = false): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_glass_clock_weather)
            bindWeather(context, views, R.id.cw_icon, R.id.cw_weather, preview)
            val setup = Intent(context, WeatherSetupActivity::class.java)
            views.setOnClickPendingIntent(R.id.widget_root, Glass.activity(context, setup, 3))
            return views
        }

        /**
         * Fills an icon + text pair with the current weather: "32°C" and a white icon,
         * or a short hint (no icon) while there is no city or no data yet.
         */
        fun bindWeather(context: Context, views: RemoteViews, iconId: Int, textId: Int, preview: Boolean) {
            val snapshot = WeatherRepository.cached(context)
                ?: if (preview) WeatherRepository.Snapshot(32, 34, 33, 26, 2, 60, 10) else null
            if (snapshot == null) {
                views.setViewVisibility(iconId, android.view.View.GONE)
                views.setTextViewText(
                    textId,
                    if (WeatherRepository.savedPlace(context) == null) "Choose a city" else "Updating…"
                )
                return
            }
            val temp = WeatherRepository.temperature(context, snapshot.temp)
            views.setViewVisibility(iconId, android.view.View.VISIBLE)
            views.setImageViewBitmap(iconId, WxIcon.bitmap(snapshot.code, isNight(context, preview)))
            views.setContentDescription(iconId, WeatherRepository.describe(snapshot.code))
            views.setTextViewText(textId, "$temp${WeatherRepository.unitLabel(context)}")
        }

        /** True between sunset and sunrise, once the city's sun times are known. */
        fun isNight(context: Context, preview: Boolean): Boolean {
            if (preview) return false
            val sun = WeatherRepository.sunTimes(context) ?: return false
            val now = Calendar.getInstance()
            val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            return minute < sun.first || minute > sun.second
        }
    }
}
