package com.glasswidgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import kotlin.math.max

/** Settings of the lock screen wallpaper, kept next to the widget settings. Every key starts with "lk_". */
object LockPrefs {

    const val BG_MOUNTAINS = 0
    const val BG_BLACK = 1
    const val BG_PHOTO = 2

    const val FMT_AUTO = 0
    const val FMT_12 = 1
    const val FMT_24 = 2

    const val OPACITY_MIN = 50
    const val OPACITY_MAX = 160
    const val SIZE_MIN = 70
    const val SIZE_MAX = 110

    private const val K_OPACITY = "lk_opacity"
    private const val K_SIZE = "lk_size"
    private const val K_POS = "lk_pos"
    private const val K_FMT = "lk_fmt"
    private const val K_DATE = "lk_date"
    private const val K_WEATHER = "lk_weather"
    private const val K_BG = "lk_bg"
    private const val K_PHOTO_VER = "lk_photo_ver"
    private const val K_ACTIVE = "lk_active"

    /** Everything the renderer needs to draw one frame. */
    data class Config(
        /** 1.0 = the reference opacity; lower is more see-through. */
        val opacity: Float,
        /** 1.0 = reference size. */
        val size: Float,
        /** 0..100, how far down the clock starts. */
        val position: Int,
        val format: Int,
        val showDate: Boolean,
        val showWeather: Boolean,
        val background: Int
    )

    fun load(context: Context): Config {
        val p = Glass.prefs(context)
        return Config(
            opacity = p.getInt(K_OPACITY, 100).coerceIn(OPACITY_MIN, OPACITY_MAX) / 100f,
            size = p.getInt(K_SIZE, 100).coerceIn(SIZE_MIN, SIZE_MAX) / 100f,
            position = p.getInt(K_POS, 22).coerceIn(0, 100),
            format = p.getInt(K_FMT, FMT_AUTO).coerceIn(FMT_AUTO, FMT_24),
            showDate = p.getBoolean(K_DATE, true),
            showWeather = p.getBoolean(K_WEATHER, true),
            background = p.getInt(K_BG, BG_MOUNTAINS).coerceIn(BG_MOUNTAINS, BG_PHOTO)
        )
    }

    fun setOpacity(context: Context, percent: Int) = putInt(context, K_OPACITY, percent)
    fun setSize(context: Context, percent: Int) = putInt(context, K_SIZE, percent)
    fun setPosition(context: Context, value: Int) = putInt(context, K_POS, value)
    fun setFormat(context: Context, value: Int) = putInt(context, K_FMT, value)
    fun setBackground(context: Context, value: Int) = putInt(context, K_BG, value)

    fun setShowDate(context: Context, on: Boolean) =
        Glass.prefs(context).edit().putBoolean(K_DATE, on).apply()

    fun setShowWeather(context: Context, on: Boolean) =
        Glass.prefs(context).edit().putBoolean(K_WEATHER, on).apply()

    /** True while the wallpaper is running, so the weather refresh keeps going for it. */
    fun isActive(context: Context): Boolean = Glass.prefs(context).getBoolean(K_ACTIVE, false)

    fun setActive(context: Context, on: Boolean) =
        Glass.prefs(context).edit().putBoolean(K_ACTIVE, on).apply()

    fun photoVersion(context: Context): Int = Glass.prefs(context).getInt(K_PHOTO_VER, 0)

    private fun putInt(context: Context, key: String, value: Int) {
        Glass.prefs(context).edit().putInt(key, value).apply()
    }

    // ---- Time text -----------------------------------------------------------------------------

    /** "9:38" in 12-hour time (no leading zero) or "09:38" in 24-hour time. */
    fun timeText(context: Context, config: Config, now: Calendar): String {
        val use24 = when (config.format) {
            FMT_12 -> false
            FMT_24 -> true
            else -> android.text.format.DateFormat.is24HourFormat(context)
        }
        val minute = now.get(Calendar.MINUTE)
        val hour24 = now.get(Calendar.HOUR_OF_DAY)
        return if (use24) {
            "%02d:%02d".format(hour24, minute)
        } else {
            val hour12 = if (hour24 % 12 == 0) 12 else hour24 % 12
            "$hour12:%02d".format(minute)
        }
    }

    // ---- Own photo -----------------------------------------------------------------------------

    private fun photoFile(context: Context) = File(context.filesDir, "lock_bg.jpg")

    fun hasPhoto(context: Context): Boolean = photoFile(context).exists()

    /** The saved photo, or null if none was chosen. */
    fun loadPhoto(context: Context): Bitmap? {
        val file = photoFile(context)
        if (!file.exists()) return null
        return try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    /**
     * Copies the chosen picture into the app (long edge at most 2400 px, turned upright) so the wallpaper
     * never depends on the gallery. Call off the main thread. Returns false if it could not be read.
     */
    fun importPhoto(context: Context, uri: Uri): Boolean {
        return try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2400) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return false

            val orientation = resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            val upright = if (degrees != 0f) {
                val matrix = Matrix().apply { postRotate(degrees) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } else {
                decoded
            }

            FileOutputStream(photoFile(context)).use { upright.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            Glass.prefs(context).edit()
                .putInt(K_PHOTO_VER, photoVersion(context) + 1)
                .putInt(K_BG, BG_PHOTO)
                .apply()
            true
        } catch (e: Exception) {
            false
        } catch (e: OutOfMemoryError) {
            false
        }
    }
}
