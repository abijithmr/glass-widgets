package com.glasswidgets

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import java.util.Calendar

/**
 * The lock screen wallpaper: the tall see-through clock, date and weather drawn on the lock screen.
 * Android does not let an ordinary app draw on the lock screen any other way, so this is a live wallpaper
 * the person sets for the lock screen only.
 *
 * Battery: one frame is drawn when the screen turns on, when the minute changes and when a setting
 * changes. Nothing runs while the screen is off and there is no animation loop.
 */
class LockWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = LockEngine()

    private inner class LockEngine : Engine() {

        private val app: Context = applicationContext
        private val renderer = LockRenderer(app)
        private var visible = false
        private var width = 0
        private var height = 0
        private var photo: Bitmap? = null
        private var photoVersion = -1
        private var receiverOn = false

        private val minuteReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                drawFrame()
            }
        }

        // Kept in a field: SharedPreferences holds its listeners weakly.
        private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (visible && key != null && (key.startsWith("lk_") || key.startsWith("w_"))) drawFrame()
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(false)
            Glass.prefs(app).registerOnSharedPreferenceChangeListener(prefListener)
            LockPrefs.setActive(app, true)
            if (WeatherRepository.savedPlace(app) != null) {
                RefreshWorker.schedule(app)
                RefreshWorker.refreshNow(app)
            }
        }

        override fun onDestroy() {
            stopMinuteUpdates()
            Glass.prefs(app).unregisterOnSharedPreferenceChangeListener(prefListener)
            LockPrefs.setActive(app, false)
            photo = null
            super.onDestroy()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
            super.onSurfaceChanged(holder, format, w, h)
            width = w
            height = h
            drawFrame()
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            drawFrame()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            if (visible) {
                startMinuteUpdates()
                drawFrame()
            } else {
                stopMinuteUpdates()
            }
        }

        private fun startMinuteUpdates() {
            if (receiverOn) return
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            app.registerReceiver(minuteReceiver, filter)
            receiverOn = true
        }

        private fun stopMinuteUpdates() {
            if (!receiverOn) return
            try {
                app.unregisterReceiver(minuteReceiver)
            } catch (e: IllegalArgumentException) {
                // already gone
            }
            receiverOn = false
        }

        private fun drawFrame() {
            if (width <= 0 || height <= 0) return
            val holder = surfaceHolder
            val canvas = lock(holder) ?: return
            try {
                val config = LockPrefs.load(app)
                renderer.draw(
                    canvas, width, height, config,
                    Calendar.getInstance(),
                    LockRenderer.currentWeather(app),
                    photoFor(config)
                )
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }

        private fun lock(holder: SurfaceHolder): Canvas? {
            return try {
                holder.lockHardwareCanvas()
            } catch (e: Exception) {
                try {
                    holder.lockCanvas()
                } catch (e2: Exception) {
                    null
                }
            }
        }

        /** The own picture, loaded once and again only when a new one was chosen. */
        private fun photoFor(config: LockPrefs.Config): Bitmap? {
            if (config.background != LockPrefs.BG_PHOTO) {
                photo = null
                photoVersion = -1
                return null
            }
            val version = LockPrefs.photoVersion(app)
            if (photo == null || version != photoVersion) {
                photo = LockPrefs.loadPhoto(app)
                photoVersion = version
            }
            return photo
        }
    }
}
