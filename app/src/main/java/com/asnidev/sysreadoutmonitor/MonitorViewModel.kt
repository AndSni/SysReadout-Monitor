package com.asnidev.sysreadoutmonitor

import android.app.Application
import android.os.Process
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.asnidev.sysreadoutmonitor.data.Consent
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.SwitchResult
import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.monitor.DnsLog
import com.asnidev.sysreadoutmonitor.monitor.DnsVpnService
import com.asnidev.sysreadoutmonitor.monitor.ShizukuBridge
import com.asnidev.sysreadoutmonitor.monitor.ShizukuSetup
import com.asnidev.sysreadoutmonitor.monitor.userOf
import com.asnidev.sysreadoutmonitor.page.Conf
import com.asnidev.sysreadoutmonitor.page.ConfAction
import com.asnidev.sysreadoutmonitor.page.ConfDialog
import com.asnidev.sysreadoutmonitor.page.Coordinator
import com.asnidev.sysreadoutmonitor.page.Env
import com.asnidev.sysreadoutmonitor.page.Page
import com.asnidev.sysreadoutmonitor.page.Samplers
import com.asnidev.sysreadoutmonitor.page.Shell
import com.asnidev.sysreadoutmonitor.term.Prompt
import com.asnidev.sysreadoutmonitor.widget.WidgetService
import com.asnidev.sysreadoutmonitor.widget.Widgets
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MonitorViewModel(app: Application) : AndroidViewModel(app) {

    private val srm = app as SrmApp

    // One copy for the whole process (the widget service and its notification change it too).
    val prefs: StateFlow<MonitorPrefs?> = srm.prefs
    private val current: MonitorPrefs get() = prefs.value ?: MonitorPrefs()

    /** Shared with the widget service; released when the view model goes. */
    val shizuku: ShizukuBridge = srm.acquireShizuku()
    val env = Env(app, shizuku) { current }
    val coordinator = Coordinator(Samplers.create(env), env.serial) { current.intervalSec * 1000L }

    val prompt = Prompt.text(env.hostName)

    /** The shell tab's session: kept while the app lives, so its history survives page switches. */
    val shell = Shell(env, viewModelScope)

    /** Live text size; saved when a pinch ends. */
    var textSp by mutableFloatStateOf(MonitorPrefs.DEFAULT_SP)

    /** Runtime permissions already asked for in this session (see MainActivity.runtime). */
    val asked = HashSet<Access>()

    /** A page to switch to (debug extra, or a tap that leads to another page), and a line on it to show. */
    var pendingJump by mutableStateOf<Page?>(null)
    var pendingAnchor by mutableStateOf<String?>(null)

    /** A terminal-style dialog over the pages (the widget disclaimer, the wake-lock warning). */
    var dialog by mutableStateOf<ConfDialog?>(null)

    fun jump(page: Page, anchor: String? = null) {
        pendingJump = page
        pendingAnchor = anchor
    }

    /** Follows a Bluetooth device on the scan page; the same one again stops. */
    fun track(address: String?) {
        env.tracked = if (address == env.tracked) null else address
        coordinator.poke()
    }

    init {
        viewModelScope.launch {
            val p = srm.loadedPrefs()
            // A background feature is on but its service isn't running (force-stopped, or Android refused a start
            // from the background): the app on screen may start it.
            if (p.serviceWanted && WidgetService.instance == null) WidgetService.start(app)
        }
        // The text size follows the stored setting (loaded, changed in settings, or saved after a pinch).
        viewModelScope.launch {
            prefs.filterNotNull().map { it.textSp }.distinctUntilChanged().collect { textSp = it }
        }
        // The widget list on conf follows widgets being placed, set up and removed.
        viewModelScope.launch { srm.widgets.drop(1).collect { coordinator.poke() } }
        env.poke = coordinator::poke
        // Shizuku connecting or going away changes what the visible page can show.
        viewModelScope.launch {
            shizuku.state.drop(1).collect {
                coordinator.poke()
                shell.refresh()
            }
        }
        // Bring the DNS monitor back after the app restarts, if the user left it on.
        viewModelScope.launch {
            val p = prefs.filterNotNull().first()
            if (p.dnsVpn && !DnsLog.running.value && DnsVpnService.consentIntent(app) == null) DnsVpnService.start(app)
        }
        viewModelScope.launch { DnsLog.running.drop(1).collect { coordinator.poke() } }
    }

    /** Samples the visible page until cancelled; the activity runs this while started. */
    suspend fun run() {
        prefs.filterNotNull().first()
        coordinator.run()
    }

    fun show(page: Page) {
        coordinator.visible.value = page
        if (current.lastPage != page.tab) update { it.copy(lastPage = page.tab) }
    }

    fun update(transform: (MonitorPrefs) -> MonitorPrefs) {
        srm.updatePrefs(transform)
        coordinator.poke()
    }

    fun conf(action: ConfAction) {
        when (action) {
            is ConfAction.License -> {
                val open = env.openLicences
                env.openLicences = if (action.name in open) open - action.name else open + action.name
                coordinator.poke()
            }
            ConfAction.ShizukuGrants -> viewModelScope.launch {
                val app = getApplication<Application>()
                val user = userOf(Process.myUid())
                if (env.missing(Access.USAGE) != null) ShizukuSetup.usage(shizuku, app.packageName, user)
                if (env.missing(Access.NOTIFICATIONS) != null) ShizukuSetup.notifications(shizuku, app.packageName, user)
                coordinator.poke()
            }
            ConfAction.Widgets -> setWidgets(!current.widgetsOn)
            ConfAction.WidgetWakeLock -> if (current.widgetWakeLock) update { it.copy(widgetWakeLock = false) } else dialog = ConfDialog.WAKE_LOCK
            ConfAction.WakeLockOn -> {
                dialog = null
                update { Conf.apply(it, action) }
            }
            ConfAction.CloseDialog -> dialog = null
            ConfAction.TextSize -> {
                textSp = MonitorPrefs.DEFAULT_SP
                update { Conf.apply(it, action) }
            }
            else -> update { Conf.apply(it, action) }
        }
    }

    /**
     * Switches the live widgets and their readout notification on together, as 0.2.0 did, or both
     * off. On needs the current consent: without it, the disclaimer shows and nothing changes.
     * Off keeps the consent, the history and the settings.
     */
    fun setWidgets(on: Boolean) {
        dialog = null
        if (on && Consent.switch(current, Feature.WIDGETS, true) is SwitchResult.NeedsConsent) {
            dialog = ConfDialog.DISCLAIMER
            return
        }
        // Each switch again on the newest settings: without the consent there, nothing switches on.
        val features = listOf(Feature.WIDGETS, Feature.READOUT)
        update { p -> features.fold(p) { acc, f -> (Consent.switch(acc, f, on) as? SwitchResult.Applied)?.prefs ?: acc } }
        runWidgets(on)
    }

    /**
     * The disclaimer's answer "accept" (and the debug extra): the only place that stores the
     * consent. Then widgets and their readout go on, as [setWidgets] does.
     */
    fun acceptWidgetsConsent() {
        dialog = null
        val now = System.currentTimeMillis()
        update { p ->
            val accepted = Consent.accept(p, Feature.WIDGETS, srm.installedAt, now)
            (Consent.switch(accepted, Feature.READOUT, true) as? SwitchResult.Applied)?.prefs ?: accepted
        }
        runWidgets(true)
    }

    /**
     * Starts or stops the service after a switch. Not decided on [current]: before the settings
     * are loaded, update() applies the change later. The status-bar value can't be on yet (no
     * switch for it), so off stops the service.
     */
    private fun runWidgets(on: Boolean) {
        val app = getApplication<Application>()
        if (on) {
            WidgetService.start(app)
        } else {
            WidgetService.stop(app)
            // Without a running service nobody else tells the widgets.
            viewModelScope.launch { Widgets.refresh(app) }
        }
    }

    fun setDnsMonitor(on: Boolean) {
        update { it.copy(dnsVpn = on) }
        if (on) DnsVpnService.start(getApplication()) else DnsVpnService.stop(getApplication())
    }

    fun zoomBy(factor: Float) {
        textSp = (textSp * factor).coerceIn(MonitorPrefs.MIN_SP, MonitorPrefs.MAX_SP)
    }

    fun saveTextSize() {
        textSp = (textSp * 2).roundToInt() / 2f
        update { it.copy(textSp = textSp) }
    }

    /** Back from system settings or the Shizuku app: access may have changed. */
    fun resumed() {
        shizuku.refresh()
        coordinator.poke()
    }

    override fun onCleared() {
        env.scope.cancel()
        // The last user switches it off, as closing the app did before the bridge was shared.
        srm.releaseShizuku()
    }
}
