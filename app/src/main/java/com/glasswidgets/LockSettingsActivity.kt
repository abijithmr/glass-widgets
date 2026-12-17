package com.glasswidgets

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import java.util.concurrent.Executors

/**
 * Lock screen settings: a live preview, clock opacity / size / position, 12 or 24 hour time,
 * date and weather, the background, and the button that sets the wallpaper on the lock screen.
 */
class LockSettingsActivity : AppCompatActivity() {

    private lateinit var preview: LockPreviewView
    private lateinit var weatherHint: View
    private lateinit var bgGroup: MaterialButtonToggleGroup
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private val pickPhoto =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                importPhoto(uri)
            } else {
                // Cancelled: put the background buttons back to what is really in use.
                selectBackground(LockPrefs.load(this).background)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_lock_settings)

        preview = findViewById(R.id.lock_preview)
        weatherHint = findViewById(R.id.lock_weather_hint)
        bgGroup = findViewById(R.id.bg_group)
        val config = LockPrefs.load(this)

        bindSlider(R.id.slider_opacity, Math.round(config.opacity * 100f).toFloat()) {
            LockPrefs.setOpacity(this, it)
        }
        bindSlider(R.id.slider_size, Math.round(config.size * 100f).toFloat()) {
            LockPrefs.setSize(this, it)
        }
        bindSlider(R.id.slider_position, config.position.toFloat()) {
            LockPrefs.setPosition(this, it)
        }

        val formatGroup = findViewById<MaterialButtonToggleGroup>(R.id.format_group)
        formatGroup.check(
            when (config.format) {
                LockPrefs.FMT_12 -> R.id.fmt_12
                LockPrefs.FMT_24 -> R.id.fmt_24
                else -> R.id.fmt_auto
            }
        )
        formatGroup.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            LockPrefs.setFormat(
                this,
                when (id) {
                    R.id.fmt_12 -> LockPrefs.FMT_12
                    R.id.fmt_24 -> LockPrefs.FMT_24
                    else -> LockPrefs.FMT_AUTO
                }
            )
            preview.refresh()
        }

        findViewById<MaterialSwitch>(R.id.switch_date).apply {
            isChecked = config.showDate
            setOnCheckedChangeListener { _, on ->
                LockPrefs.setShowDate(this@LockSettingsActivity, on)
                preview.refresh()
            }
        }
        findViewById<MaterialSwitch>(R.id.switch_weather).apply {
            isChecked = config.showWeather
            setOnCheckedChangeListener { _, on ->
                LockPrefs.setShowWeather(this@LockSettingsActivity, on)
                preview.refresh()
            }
        }
        findViewById<Button>(R.id.btn_city).setOnClickListener {
            startActivity(Intent(this, WeatherSetupActivity::class.java))
        }

        selectBackground(config.background)
        bgGroup.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            when (id) {
                R.id.bg_black -> LockPrefs.setBackground(this, LockPrefs.BG_BLACK)
                R.id.bg_photo -> {
                    if (LockPrefs.hasPhoto(this)) {
                        LockPrefs.setBackground(this, LockPrefs.BG_PHOTO)
                    } else {
                        pickPhoto.launch("image/*")
                    }
                }
                else -> LockPrefs.setBackground(this, LockPrefs.BG_MOUNTAINS)
            }
            preview.refresh()
        }
        findViewById<Button>(R.id.btn_photo).setOnClickListener { pickPhoto.launch("image/*") }

        findViewById<Button>(R.id.btn_set).setOnClickListener { openWallpaperPicker() }
    }

    override fun onResume() {
        super.onResume()
        // The city or the saved weather may have changed on the city screen.
        weatherHint.visibility = if (WeatherRepository.savedPlace(this) == null) View.VISIBLE else View.GONE
        preview.refresh()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    private fun bindSlider(id: Int, start: Float, onChange: (Int) -> Unit) {
        val slider = findViewById<Slider>(id)
        slider.value = start.coerceIn(slider.valueFrom, slider.valueTo)
        slider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                onChange(value.toInt())
                preview.refresh()
            }
        }
    }

    private fun selectBackground(background: Int) {
        bgGroup.check(
            when (background) {
                LockPrefs.BG_BLACK -> R.id.bg_black
                LockPrefs.BG_PHOTO -> R.id.bg_photo
                else -> R.id.bg_mountains
            }
        )
    }

    private fun importPhoto(uri: Uri) {
        worker.execute {
            val ok = LockPrefs.importPhoto(this, uri)
            main.post {
                if (isFinishing || isDestroyed) return@post
                if (ok) {
                    selectBackground(LockPrefs.BG_PHOTO)
                    preview.refresh()
                } else {
                    Toast.makeText(this, R.string.lock_photo_failed, Toast.LENGTH_LONG).show()
                    selectBackground(LockPrefs.load(this).background)
                }
            }
        }
    }

    /** Opens the system preview of the wallpaper, where "Lock screen" is chosen. */
    private fun openWallpaperPicker() {
        val component = ComponentName(this, LockWallpaperService::class.java)
        try {
            startActivity(
                Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                    .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
            )
        } catch (e: ActivityNotFoundException) {
            try {
                startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
            } catch (e2: ActivityNotFoundException) {
                Toast.makeText(this, R.string.lock_picker_missing, Toast.LENGTH_LONG).show()
            }
        }
    }
}
