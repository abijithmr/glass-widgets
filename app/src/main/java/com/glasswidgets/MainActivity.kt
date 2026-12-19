package com.glasswidgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

/** The home screen of the app: a live stage, look controls and the widget library. */
class MainActivity : AppCompatActivity() {

    private var adapter: WidgetAdapter? = null

    // The system picker needs no storage permission; only the chosen picture is shared with us.
    private val pickPhoto = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importBackdrop(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val widgetAdapter = WidgetAdapter(
            all = WidgetCatalog.entries(),
            // Widgets already on the home screen pick up the new style or colour.
            onLookChanged = { Glass.refreshAll(this) },
            onAdd = { pin(it) },
            onPickPhoto = { pickPhoto.launch(arrayOf("image/*")) }
        )
        adapter = widgetAdapter

        findViewById<RecyclerView>(R.id.widget_list).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            // Items are redrawn in place; the default cross-fade would flash the stage.
            itemAnimator = null
            // Keep a few more cards ready so scrolling back does not rebind them.
            setItemViewCacheSize(6)
            adapter = widgetAdapter
        }
    }

    /** Redraw the library cards, e.g. after the System Monitor look changed. */
    fun refreshLibrary() {
        adapter?.refreshLook()
    }

    override fun onResume() {
        super.onResume()
        // The count of widgets on the home screen may have changed while away.
        adapter?.refreshHeader()
        // The Scratchpad mode or font and the System Monitor look are changed outside this screen.
        adapter?.refreshOutsideLooks()
    }

    private fun importBackdrop(uri: Uri) {
        val appContext = applicationContext
        Executors.newSingleThreadExecutor().execute {
            val saved = Look.saveBackdrop(appContext, uri)
            runOnUiThread {
                if (saved) {
                    Glass.setScene(this, Look.scenes.indexOfFirst { it.photo })
                    adapter?.refreshLook()
                } else {
                    Toast.makeText(this, R.string.photo_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun pin(entry: WidgetEntry) {
        val manager = getSystemService(AppWidgetManager::class.java)
        if (manager != null && manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(ComponentName(this, entry.provider), null, null)
        } else {
            Toast.makeText(this, R.string.pin_not_supported, Toast.LENGTH_LONG).show()
        }
    }
}
