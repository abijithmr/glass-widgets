package com.glasswidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Outline
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import java.util.Calendar

/** A small phone-shaped preview of the lock screen, drawn by the same code as the wallpaper. */
class LockPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val renderer = LockRenderer(context.applicationContext)
    private var photo: Bitmap? = null
    private var photoVersion = -1

    init {
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, 28f * resources.displayMetrics.density)
            }
        }
    }

    /** Redraws with the current settings, the time and the weather. */
    fun refresh() = invalidate()

    override fun onDraw(canvas: Canvas) {
        val config = LockPrefs.load(context)
        val image = if (config.background == LockPrefs.BG_PHOTO) {
            val version = LockPrefs.photoVersion(context)
            if (photo == null || version != photoVersion) {
                photo = LockPrefs.loadPhoto(context)
                photoVersion = version
            }
            photo
        } else {
            null
        }
        renderer.draw(
            canvas, width, height, config,
            Calendar.getInstance(),
            LockRenderer.currentWeather(context),
            image
        )
    }
}
