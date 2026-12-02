package com.asnidev.sysreadoutmonitor

import android.app.Application
import android.content.Context
import android.util.Log
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.SettingsStore
import com.asnidev.sysreadoutmonitor.monitor.ShizukuBridge
import com.asnidev.sysreadoutmonitor.widget.WidgetPrefs
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the activity, the widget service and the receivers share in one process:
 * the settings (one copy, so a change from the notification isn't overwritten by
 * the activity's older copy) and one [ShizukuBridge].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SrmApp : Application() {

    val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.w("SRM", "app task failed", e) },
    )
    /** Writes go out one at a time, each with the newest settings. */
    private val writer = Dispatchers.IO.limitedParallelism(1)
    private val store by lazy { SettingsStore(this) }

    private val _prefs = MutableStateFlow<MonitorPrefs?>(null)
    /** Null until loaded (a few ms after start). */
    val prefs: StateFlow<MonitorPrefs?> = _prefs

    private val _widgets = MutableStateFlow<Map<Int, WidgetPrefs>?>(null)
    val widgets: StateFlow<Map<Int, WidgetPrefs>?> = _widgets

    override fun onCreate() {
        super.onCreate()
        scope.launch(writer) {
            val stored = store.prefs.first()
            val prefs = stored.forInstall(installedAt)
            if (prefs.backgroundAccepted != stored.backgroundAccepted || prefs.anyFeatureOn != stored.anyFeatureOn) {
                // Restored from another phone (or reinstalled): no consent here yet.
                Log.i("SRM", "background consent from another install; background features off until accepted here")
            }
            if (stored.widgetMapStale(installedAt)) {
                // The widget ids belong to another install's launcher, with or without a consent.
                store.updateWidgets { emptyMap() }
            }
            if (prefs != stored) store.update { prefs }
            _prefs.compareAndSet(null, prefs)
            _widgets.compareAndSet(null, store.widgets.first())
        }
    }

    /** When this install was first installed; kept by updates, new after a restore to another phone. */
    val installedAt: Long by lazy {
        runCatching { packageManager.getPackageInfo(packageName, 0).firstInstallTime }.getOrDefault(0L)
    }

    suspend fun loadedPrefs(): MonitorPrefs = _prefs.filterNotNull().first()

    suspend fun loadedWidgets(): Map<Int, WidgetPrefs> = _widgets.filterNotNull().first()

    /** Changes the settings now (once loaded) and saves them. */
    fun updatePrefs(transform: (MonitorPrefs) -> MonitorPrefs) {
        if (_prefs.value == null) {
            scope.launch {
                loadedPrefs()
                updatePrefs(transform)
            }
            return
        }
        _prefs.update { it?.let(transform) }
        scope.launch(writer) { _prefs.value?.let { latest -> store.update { latest } } }
    }

    fun updateWidgets(transform: (Map<Int, WidgetPrefs>) -> Map<Int, WidgetPrefs>) {
        if (_widgets.value == null) {
            scope.launch {
                loadedWidgets()
                updateWidgets(transform)
            }
            return
        }
        _widgets.update { it?.let(transform) }
        scope.launch(writer) { _widgets.value?.let { latest -> store.updateWidgets { latest } } }
    }

    private var bridge: ShizukuBridge? = null
    private var shizukuUsers = 0

    /**
     * The process's Shizuku bridge, switched on while someone uses it (the activity's
     * view model, the widget service when a widget shows a Shizuku metric). Each call
     * needs one [releaseShizuku].
     */
    @Synchronized
    fun acquireShizuku(): ShizukuBridge {
        val b = bridge ?: ShizukuBridge(this).also { bridge = it }
        if (shizukuUsers++ == 0) b.setEnabled(true)
        return b
    }

    /** The last user gone: no Shizuku listeners, no helper process (as when the app closed before). */
    @Synchronized
    fun releaseShizuku() {
        if (shizukuUsers == 0) return
        if (--shizukuUsers == 0) bridge?.setEnabled(false)
    }

    companion object {
        fun of(context: Context): SrmApp = context.applicationContext as SrmApp
    }
}
