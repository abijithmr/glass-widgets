package com.glasswidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * What the widget previews sit on, and the "today" highlight colour. A preview backdrop stands in
 * for the user's wallpaper, so the choices are plain: a dark one, a light one, or their own photo.
 */
object Look {

    class Scene(val name: String, val colors: IntArray, val photo: Boolean = false)

    class Accent(val name: String, val color: Int, val pillRes: Int)

    val scenes: List<Scene> = listOf(
        Scene("Graphite", intArrayOf(0xFF111318.toInt(), 0xFF2B3038.toInt(), 0xFF5B6270.toInt())),
        Scene("Daylight", intArrayOf(0xFFE9E6E0.toInt(), 0xFFCDD3DA.toInt(), 0xFFA9B4C2.toInt())),
        Scene("Photo", IntArray(0), photo = true)
    )

    /** White, or the app's one accent. */
    val accents: List<Accent> = listOf(
        Accent("White", 0xFFF2F2F2.toInt(), R.drawable.glass_day_pill),
        Accent("Amber", 0xFFF2B84B.toInt(), R.drawable.glass_day_pill_accent)
    )

    private const val BACKDROP_FILE = "backdrop.jpg"
    private const val MAX_EDGE = 1600

    private var cached: Bitmap? = null
    private var cachedStamp = 0L

    private fun backdropFile(context: Context) = File(context.filesDir, BACKDROP_FILE)

    fun hasPhoto(context: Context): Boolean = backdropFile(context).exists()

    private fun photo(context: Context): Bitmap? {
        val file = backdropFile(context)
        if (!file.exists()) return null
        if (cached == null || cachedStamp != file.lastModified()) {
            cached = BitmapFactory.decodeFile(file.path)
            cachedStamp = file.lastModified()
        }
        return cached
    }

    /**
     * Copies the chosen picture into the app, scaled down. Reading it through the system picker
     * needs no storage permission. Call off the main thread.
     */
    fun saveBackdrop(context: Context, uri: Uri): Boolean {
        try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return false
            val temp = File(context.filesDir, "backdrop.tmp")
            FileOutputStream(temp).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            bitmap.recycle()
            if (!temp.renameTo(backdropFile(context))) return false
            cached = null
            return true
        } catch (e: Exception) {
            return false
        }
    }

    /** The backdrop for a scene. Without a saved photo, the photo scene shows Graphite. */
    fun sceneDrawable(context: Context, scene: Scene, radiusPx: Float, oval: Boolean = false): Drawable {
        val bitmap = if (scene.photo) photo(context) else null
        if (bitmap != null) return CoverDrawable(bitmap, radiusPx, oval)
        val colors = if (scene.photo) scenes[0].colors else scene.colors
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            if (oval) shape = GradientDrawable.OVAL else cornerRadius = radiusPx
        }
    }

    /** A picture scaled to fill its bounds, cropped at the edges, with rounded corners. */
    private class CoverDrawable(
        private val bitmap: Bitmap,
        private val radius: Float,
        private val oval: Boolean
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        private val matrix = Matrix()
        private val rect = RectF()

        override fun onBoundsChange(bounds: Rect) {
            if (bounds.isEmpty) return
            val scale = maxOf(
                bounds.width().toFloat() / bitmap.width,
                bounds.height().toFloat() / bitmap.height
            )
            matrix.setScale(scale, scale)
            matrix.postTranslate(
                bounds.left + (bounds.width() - bitmap.width * scale) / 2f,
                bounds.top + (bounds.height() - bitmap.height * scale) / 2f
            )
            shader.setLocalMatrix(matrix)
            paint.shader = shader
            rect.set(bounds)
        }

        override fun draw(canvas: Canvas) {
            if (rect.isEmpty) return
            if (oval) canvas.drawOval(rect, paint) else canvas.drawRoundRect(rect, radius, radius, paint)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
