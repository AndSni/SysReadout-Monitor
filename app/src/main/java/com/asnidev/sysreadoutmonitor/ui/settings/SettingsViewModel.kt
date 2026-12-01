package com.asnidev.sysreadoutmonitor.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.asnidev.sysreadoutmonitor.BuildConfig
import com.asnidev.sysreadoutmonitor.SrmApp
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.monitor.ShizukuBridge
import com.asnidev.sysreadoutmonitor.monitor.ShizukuState
import com.asnidev.sysreadoutmonitor.page.Page
import com.asnidev.sysreadoutmonitor.page.PageOrder
import com.asnidev.sysreadoutmonitor.widget.WidgetPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * The settings screens' state. The settings and the widget map are the process's one copy in
 * [SrmApp] (the pages, the widget service and the notification read and change the same), so a
 * change here shows on the pages at once.
 */
class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val srm = app as SrmApp

    /** Null for a few ms after a cold start, until the settings are loaded. */
    val prefs: StateFlow<MonitorPrefs?> = srm.prefs

    /** The placed widgets' settings by appWidgetId; null until loaded. */
    val widgets: StateFlow<Map<Int, WidgetPrefs>?> = srm.widgets

    /** The process's Shizuku bridge, held while settings are open; released in [onCleared]. */
    val shizuku: ShizukuBridge = srm.acquireShizuku()
    val shizukuState: StateFlow<ShizukuState> = shizuku.state

    private val _resumes = MutableStateFlow(0)

    /**
     * Counts the activity's resumes. Access states (permissions, special access, battery
     * optimisation) have no callback: read them again in a `remember(resumes)` or a
     * `LaunchedEffect(resumes)` so a return from Android's settings shows the new state.
     */
    val resumes: StateFlow<Int> = _resumes

    /** "0.2.0", with " (debug)" in debug builds. */
    val version: String = BuildConfig.VERSION_NAME + if (BuildConfig.DEBUG) " (debug)" else ""

    /** Changes the settings now (once loaded) and saves them. */
    fun update(transform: (MonitorPrefs) -> MonitorPrefs) = srm.updatePrefs(transform)

    /** Shows a hidden page, or hides a shown one unless it is the last ([PageOrder.canHide]). */
    fun togglePage(page: Page) = update { PageOrder.toggle(it, page) }

    /** "Undo" after a hide: shows [page] again (not a toggle, so a second tap meanwhile cannot hide it). */
    fun showPage(page: Page) = update { PageOrder.show(it, page) }

    /** "Move up" (-1) and "Move down" (+1). */
    fun movePage(page: Page, delta: Int) = update { PageOrder.moveBy(it, page, delta) }

    /** The end of a drag: [page] to [toIndex] in [PageOrder.order]. */
    fun movePageTo(page: Page, toIndex: Int) = update { PageOrder.move(it, page, toIndex) }

    /** Text size from the slider: 8 to 20 sp in 0.5 steps. */
    fun setTextSize(sp: Float) = update {
        it.copy(textSp = (Math.round(sp * 2) / 2f).coerceIn(MonitorPrefs.MIN_SP, MonitorPrefs.MAX_SP))
    }

    /** Page refresh interval; only [MonitorPrefs.INTERVALS] are taken. */
    fun setInterval(sec: Int) {
        if (sec in MonitorPrefs.INTERVALS) update { it.copy(intervalSec = sec) }
    }

    /** "Copy settings as text"; null before the settings are loaded. */
    fun settingsText(): String? {
        val p = prefs.value ?: return null
        return SettingsText.confText(p, widgets.value.orEmpty(), version)
    }

    /** The activity is in front again (also back from Android's settings or the Shizuku app). */
    fun resumed() {
        shizuku.refresh()
        _resumes.update { it + 1 }
    }

    override fun onCleared() {
        srm.releaseShizuku()
    }
}
