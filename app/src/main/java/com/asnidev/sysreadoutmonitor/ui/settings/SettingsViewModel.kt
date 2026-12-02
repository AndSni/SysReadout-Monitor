package com.asnidev.sysreadoutmonitor.ui.settings

import android.app.Application
import android.os.Process
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.asnidev.sysreadoutmonitor.BuildConfig
import com.asnidev.sysreadoutmonitor.SrmApp
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.SwitchResult
import com.asnidev.sysreadoutmonitor.monitor.DnsLog
import com.asnidev.sysreadoutmonitor.monitor.DnsVpnService
import com.asnidev.sysreadoutmonitor.monitor.ShizukuBridge
import com.asnidev.sysreadoutmonitor.monitor.ShizukuSetup
import com.asnidev.sysreadoutmonitor.monitor.ShizukuState
import com.asnidev.sysreadoutmonitor.monitor.UsageSource
import com.asnidev.sysreadoutmonitor.monitor.userOf
import com.asnidev.sysreadoutmonitor.page.Page
import com.asnidev.sysreadoutmonitor.page.PageOrder
import com.asnidev.sysreadoutmonitor.widget.Background
import com.asnidev.sysreadoutmonitor.widget.WidgetPrefs
import com.asnidev.sysreadoutmonitor.widget.WidgetService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

    private val bridge = MutableStateFlow<ShizukuBridge?>(null)

    /**
     * The process's Shizuku bridge while a screen that shows its state is on top
     * ([Route.needsShizuku], see [holdShizuku]); null on the other screens.
     */
    val shizuku: ShizukuBridge? get() = bridge.value

    /**
     * The live Shizuku state; null while it is not known: the bridge is not held yet (it is taken
     * after the first frame), or its first check still runs. A held bridge reports OFF only
     * before that check, so OFF here is "checking" too, never a state to show.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val shizukuState: StateFlow<ShizukuState?> = bridge
        .flatMapLatest { b -> b?.state?.map { s -> s.takeIf { it != ShizukuState.OFF } } ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Shizuku runs through Sui (root). */
    val shizukuIsSui: Boolean get() = bridge.value?.isSui == true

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

    /**
     * Holds the Shizuku bridge while [wanted] (one acquire at most, so calling it again on each
     * composition, also after a rotation, changes nothing). The host calls it with the route on
     * top; [onCleared] lets go when the activity finishes.
     */
    fun holdShizuku(wanted: Boolean) {
        val held = bridge.value
        if (wanted && held == null) {
            bridge.value = srm.acquireShizuku()
        } else if (!wanted && held != null) {
            bridge.value = null
            srm.releaseShizuku()
        }
    }

    /**
     * The Shizuku card's buttons, except the download page (the screen opens that link).
     * The bridge is held on the screen that shows the card; without it nothing happens.
     */
    fun shizukuAction(action: ShizukuAction) {
        val b = bridge.value ?: return
        when (action) {
            ShizukuAction.INSTALL, ShizukuAction.UPDATE -> Unit
            ShizukuAction.OPEN_APP -> b.openApp()
            ShizukuAction.ALLOW -> b.requestPermission()
            ShizukuAction.RESTART_HELPER -> b.restartHelper()
            ShizukuAction.GRANT_ACCESS -> viewModelScope.launch {
                val app = getApplication<Application>()
                val user = userOf(Process.myUid())
                // Each one only if missing: the same as the conf page's 4_access.
                if (!UsageSource(app).hasAccess()) ShizukuSetup.usage(b, app.packageName, user)
                if (app.packageName !in NotificationManagerCompat.getEnabledListenerPackages(app)) {
                    ShizukuSetup.notifications(b, app.packageName, user)
                }
                _resumes.update { it + 1 }
            }
        }
    }

    /** The DNS monitor's switch, after Android's VPN consent ([com.asnidev.sysreadoutmonitor.ui.Grants.vpn]). */
    fun setDnsMonitor(on: Boolean) {
        update { it.copy(dnsVpn = on) }
        val app = getApplication<Application>()
        if (on) DnsVpnService.start(app) else DnsVpnService.stop(app)
        _resumes.update { it + 1 }
    }

    // Background features (phase 4). Background is the one place that starts and stops the service.

    /** The background service runs in this process. */
    val serviceRunning: StateFlow<Boolean> = WidgetService.running

    private val _notice = MutableStateFlow<Notice?>(null)

    /** A one-time message for the snackbar of whatever screen is on top; [noticeShown] clears it. */
    val notice: StateFlow<Notice?> = _notice

    fun showNotice(n: Notice) {
        _notice.value = n
    }

    fun noticeShown() {
        _notice.value = null
    }

    /**
     * The feature that waits for the notification permission's answer (asked after it went on).
     * In the view model, so a rotation while Android's dialog shows does not lose it.
     */
    private var waitingForNotifications: Feature? = null

    /** A switch on a settings screen; [SwitchResult.NeedsConsent] means: open the consent screen. */
    fun setFeature(f: Feature, on: Boolean): SwitchResult = Background.setFeature(getApplication(), f, on)

    /**
     * "Accept, switch on" of the consent screen, and "Accept and switch on" of the widget configure
     * screen's consent sheet (both show [ConsentText]). The only caller of [Background.accept] in the app UI.
     */
    fun accept(f: Feature?) = Background.accept(getApplication(), f)

    /** True when [f] went on and Android must now ask for the notification permission (see [Background.needsNotificationPermission]). */
    fun needsNotificationPermission(f: Feature): Boolean = Background.needsNotificationPermission(getApplication(), f)

    /** Call right before `Grants.askNotificationPermission()` for [f]. */
    fun waitForNotifications(f: Feature) {
        waitingForNotifications = f
        // The service must not switch the feature off while Android's dialog waits for the answer.
        Background.notificationAskAt = android.os.SystemClock.elapsedRealtime()
    }

    /**
     * Android's answer. Refused: the status-bar value and the readout exist only as
     * notifications, so the feature goes off again (spec 5.2) and a snackbar says why.
     */
    fun notificationsAnswered(granted: Boolean) {
        val f = waitingForNotifications
        waitingForNotifications = null
        Background.notificationAskAt = 0L
        _resumes.update { it + 1 }
        if (granted || f == null || f == Feature.WIDGETS) return
        Background.setFeature(getApplication(), f, false)
        showNotice(Notice("Notifications are blocked.", NoticeAction.NOTIFICATION_SETTINGS))
    }

    fun withdraw() = Background.withdraw(getApplication())

    fun clearHistory() {
        Background.clearHistory(getApplication())
        _resumes.update { it + 1 }
    }

    /** "Start now" on a status card; false when Android does not allow it. */
    fun startService(): Boolean = Background.startNow(getApplication())

    /** The DNS monitor runs (it can be switched on and still not run: another VPN took over). */
    val dnsRunning: StateFlow<Boolean> = DnsLog.running

    /** The activity is in front again (also back from Android's settings or the Shizuku app). */
    fun resumed() {
        bridge.value?.refresh()
        _resumes.update { it + 1 }
    }

    /** An answer came back from a dialog: read the access states again. */
    fun accessChanged() {
        _resumes.update { it + 1 }
    }

    override fun onCleared() {
        holdShizuku(false)
    }
}

/** A one-time snackbar message, with an optional action. */
data class Notice(val text: String, val action: NoticeAction? = null)

enum class NoticeAction(val label: String) {
    /** Android's notification settings for SR Monitor. */
    NOTIFICATION_SETTINGS("Settings"),
}
