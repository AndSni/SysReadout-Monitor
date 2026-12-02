package com.asnidev.sysreadoutmonitor.widget

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.widget.LinearLayout
import com.asnidev.sysreadoutmonitor.SrmApp

/**
 * Debug builds only. Hosts one widget of each kind, so they can be checked and measured
 * without placing them on a launcher by hand. Needs, once:
 * `adb shell appwidget grantbind --package com.sysreadoutmonitor.app`.
 *
 * `am start -n <pkg>/com.asnidev.sysreadoutmonitor.widget.DebugWidgetHost` binds (first time) and shows them;
 * `--es graph mem,bat --ei window 15` sets the graph, `--ei transparency 50` all backgrounds,
 * `--es background 1D99F3` all background colours, `--ez reset true` deletes the hosted widgets.
 */
class DebugWidgetHost : Activity() {

    private lateinit var host: AppWidgetHost

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        host = AppWidgetHost(this, HOST_ID)
        if (intent.getBooleanExtra("reset", false)) {
            host.deleteHost()
            finish()
            return
        }
        val manager = AppWidgetManager.getInstance(this)
        val app = SrmApp.of(this)
        // Grey, like a wallpaper: the widgets' own background and transparency show against it.
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF8A9A7B.toInt())
        }
        val sizes = mapOf(WidgetKind.DIGITS to (300 to 140), WidgetKind.GAUGE to (140 to 140), WidgetKind.GRAPH to (300 to 180))
        Widgets.providers.forEach { (kind, cls) ->
            val provider = ComponentName(this, cls)
            var id = host.appWidgetIds.firstOrNull { manager.getAppWidgetInfo(it)?.provider == provider }
            if (id == null) {
                val fresh = host.allocateAppWidgetId()
                if (!manager.bindAppWidgetIdIfAllowed(fresh, provider)) {
                    Log.w("SRM", "bind not allowed: run adb shell appwidget grantbind --package $packageName")
                    host.deleteAppWidgetId(fresh)
                    return@forEach
                }
                id = fresh
            }
            val (w, h) = sizes.getValue(kind)
            manager.updateAppWidgetOptions(
                id,
                Bundle().apply {
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h)
                },
            )
            var prefs = WidgetPrefs(kind)
            if (kind == WidgetKind.GRAPH) {
                intent.getStringExtra("graph")?.let { prefs = prefs.copy(metrics = it.split(',')) }
                if (intent.hasExtra("window")) prefs = prefs.copy(windowMin = intent.getIntExtra("window", 60))
            }
            if (intent.hasExtra("transparency")) prefs = prefs.copy(transparency = intent.getIntExtra("transparency", 20))
            intent.getStringExtra("background")?.let { WidgetPrefs.parseHex(it) }?.let { prefs = prefs.copy(background = it) }
            val chosen = prefs.normalized()
            app.updateWidgets { it + (id to chosen) }
            val view = host.createView(this, id, manager.getAppWidgetInfo(id))
            fun px(dp: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), resources.displayMetrics).toInt()
            column.addView(view, LinearLayout.LayoutParams(px(w), px(h)).apply { setMargins(px(8), px(8), px(8), px(8)) })
        }
        setContentView(column)
    }

    override fun onStart() {
        super.onStart()
        host.startListening()
    }

    override fun onStop() {
        host.stopListening()
        super.onStop()
    }

    private companion object {
        const val HOST_ID = 0x5352
    }
}
