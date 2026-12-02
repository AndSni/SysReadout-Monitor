package com.asnidev.sysreadoutmonitor

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.ReadoutLock
import com.asnidev.sysreadoutmonitor.data.StatusLock
import com.asnidev.sysreadoutmonitor.data.SwitchResult
import com.asnidev.sysreadoutmonitor.monitor.ShizukuState
import com.asnidev.sysreadoutmonitor.page.Page
import com.asnidev.sysreadoutmonitor.term.Tap
import com.asnidev.sysreadoutmonitor.ui.Grants
import com.asnidev.sysreadoutmonitor.ui.MonitorScreen
import com.asnidev.sysreadoutmonitor.ui.settings.Route
import com.asnidev.sysreadoutmonitor.ui.settings.SettingsActivity
import com.asnidev.sysreadoutmonitor.widget.Background
import com.asnidev.sysreadoutmonitor.widget.Metric
import com.asnidev.sysreadoutmonitor.widget.NotifActions
import com.asnidev.sysreadoutmonitor.widget.NotifKind
import com.asnidev.sysreadoutmonitor.widget.StatusIcon
import com.asnidev.sysreadoutmonitor.widget.StatusIconRenderer
import kotlinx.coroutines.Dispatchers
import java.io.File
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val vm: MonitorViewModel by viewModels()

    // The page links' grant flows, shared with the settings.
    private val grants = Grants(
        this,
        onChanged = { vm.resumed() },
        onShizuku = { shizuku() },
        onDnsMonitor = { on -> vm.setDnsMonitor(on) },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        // Only a fresh start; after a rotation or process restore the pager already has its page.
        if (savedInstanceState == null) openPage(intent)
        debugExtras(intent)
        // Only a fresh start: after a process restore the system brings the settings back itself.
        if (savedInstanceState == null) debugSettings(intent)
        // Sampling runs only while the activity is visible.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { vm.run() } }
        setContent { MonitorScreen(vm, ::onTap, onSettings = ::openSettings) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openPage(intent)
        debugExtras(intent)
        debugSettings(intent)
    }

    /** The gear on the tab strip. The pages stay below; back returns to the same page. */
    private fun openSettings() {
        open(SettingsActivity.intent(this))
    }

    /** A tap on a widget or the widget notification opens the page it belongs to. */
    private fun openPage(intent: Intent?) {
        val page = intent?.getStringExtra(EXTRA_PAGE)?.let(Page::byTab) ?: return
        // The activity is exported: the anchor only names a line to scroll to; anything unknown is ignored.
        val anchor = intent.getStringExtra(EXTRA_ANCHOR)?.takeIf { it.length <= MAX_ANCHOR }
        vm.jump(page, anchor)
    }

    override fun onResume() {
        super.onResume()
        vm.resumed()
    }

    override fun onStop() {
        super.onStop()
        vm.shell.stopForBackground()
    }

    private fun onTap(tap: Tap) {
        when (tap) {
            is Tap.Goto -> vm.jump(tap.page, tap.anchor)
            is Tap.Track -> vm.track(tap.address)
            is Tap.Intent -> open(Intent(tap.action))
            is Tap.Grant -> grants.grant(tap.access)
            is Tap.DnsMonitor -> grants.vpn(tap.on)
            Tap.AppSettings -> grants.appSettings()
            is Tap.Settings -> open(SettingsActivity.intent(this, Route.parse(tap.route)))
            is Tap.Url -> open(Intent(Intent.ACTION_VIEW, Uri.parse(tap.url)))
        }
    }

    private fun shizuku() = lifecycleScope.launch {
        val bridge = vm.shizuku
        bridge.refreshNow()
        // The setup steps in settings, before sending anyone to a download page.
        val guide = { open(SettingsActivity.intent(this@MainActivity, Route.ACCESS_SHIZUKU)) }
        when (bridge.state.value) {
            ShizukuState.NOT_INSTALLED, ShizukuState.UNSUPPORTED, ShizukuState.OFF -> guide()
            // Starting it is up to the user (wireless debugging, adb or root), in the Shizuku app.
            ShizukuState.NOT_RUNNING -> if (!bridge.openApp()) guide()
            ShizukuState.NO_PERMISSION -> bridge.requestPermission()
            ShizukuState.FAILING -> bridge.restartHelper()
            ShizukuState.CONNECTING, ShizukuState.READY -> vm.resumed()
        }
    }

    private fun open(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    /**
     * Debug builds only, so states can be looked at without tapping through the UI:
     * `--es page cpu` opens a page (`--es anchor shizuku` scrolls to that line), `--ef textsp 20`
     * sets the text size (not saved), `--es track <address>` follows a Bluetooth device,
     * `--es run "<command>"` types a command into the shell tab, `--ez interrupt true` is ^C.
     * `--es widgets on|off` and `--es readout on|off` switch those features without the consent screen
     * (on stores the consent when it is missing, as the screen's "Accept" does), `--ei widget_interval 5`
     * and `--ez widget_wake_lock true` set those settings.
     * Notifications: `--es status <metricId|off>` (a metric id also switches it on),
     * `--ez status_invert true|false`, `--es status_lock hide|show`, `--es readout_lock hide|no_values|show`,
     * `--es simulate_dismiss status|readout|service` (the broadcast a swipe sends), and
     * `--es icon_dump <text> [--ez icon_inverted true]` (writes `files/debug/icon-<text>[-inv].png`).
     */
    private fun debugExtras(intent: Intent?) {
        if (!BuildConfig.DEBUG || intent == null) return
        intent.getStringExtra("page")?.let { tab -> Page.byTab(tab)?.let { vm.jump(it, intent.getStringExtra("anchor")) } }
        if (intent.hasExtra("textsp")) {
            vm.textSp = intent.getFloatExtra("textsp", vm.textSp).coerceIn(MonitorPrefs.MIN_SP, MonitorPrefs.MAX_SP)
        }
        intent.getStringExtra("track")?.let { vm.track(it) }
        intent.getStringExtra("run")?.let { vm.shell.submit(it) }
        if (intent.getBooleanExtra("interrupt", false)) vm.shell.interrupt()
        debugFeature(intent.getStringExtra("widgets"), Feature.WIDGETS)
        debugFeature(intent.getStringExtra("readout"), Feature.READOUT)
        if (intent.hasExtra("widget_interval")) {
            val sec = intent.getIntExtra("widget_interval", 2)
            if (sec in MonitorPrefs.WIDGET_INTERVALS) vm.update { it.copy(widgetIntervalSec = sec) }
        }
        if (intent.hasExtra("widget_wake_lock")) vm.update { it.copy(widgetWakeLock = intent.getBooleanExtra("widget_wake_lock", false)) }
        debugNotifications(intent)
    }

    /** The notification extras of [debugExtras]. Debug builds only. */
    private fun debugNotifications(intent: Intent) {
        if (!BuildConfig.DEBUG) return
        intent.getStringExtra("status")?.let { v ->
            val m = Metric.byId[v]
            when {
                v == "off" -> debugFeature("off", Feature.STATUS)
                m != null && StatusIcon.eligible(m) -> {
                    vm.update { it.copy(statusMetric = m.id) }
                    debugFeature("on", Feature.STATUS)
                }
            }
        }
        if (intent.hasExtra("status_invert")) vm.update { it.copy(statusInvertCritical = intent.getBooleanExtra("status_invert", true)) }
        when (intent.getStringExtra("status_lock")) {
            "hide" -> vm.update { it.copy(statusLock = StatusLock.HIDE) }
            "show" -> vm.update { it.copy(statusLock = StatusLock.SHOW) }
        }
        when (intent.getStringExtra("readout_lock")) {
            "hide" -> vm.update { it.copy(readoutLock = ReadoutLock.HIDE) }
            "no_values" -> vm.update { it.copy(readoutLock = ReadoutLock.NO_VALUES) }
            "show" -> vm.update { it.copy(readoutLock = ReadoutLock.SHOW) }
        }
        NotifKind.byTag(intent.getStringExtra("simulate_dismiss"))?.let { kind ->
            sendBroadcast(NotifActions.intent(this, NotifActions.ACTION_DISMISSED, kind))
        }
        // Only digits and a minus, at most 3: it becomes part of a file name.
        intent.getStringExtra("icon_dump")?.takeIf { Regex("-?[0-9]{1,3}|--").matches(it) }?.let { text ->
            val inverted = intent.getBooleanExtra("icon_inverted", false)
            lifecycleScope.launch(Dispatchers.IO) {
                val dir = File(filesDir, "debug").apply { mkdirs() }
                val file = File(dir, "icon-$text${if (inverted) "-inv" else ""}.png")
                runCatching {
                    file.outputStream().use { StatusIconRenderer().draw(text, inverted).compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        }
    }

    /** `on`: the feature on, with the consent stored when missing (debug builds only, see [debugExtras]). */
    private fun debugFeature(value: String?, f: Feature) {
        if (!BuildConfig.DEBUG) return
        when (value) {
            "on" -> if (Background.setFeature(this, f, true) is SwitchResult.NeedsConsent) Background.accept(this, f)
            "off" -> Background.setFeature(this, f, false)
        }
    }

    /**
     * Debug builds only: `--es settings <route> [--es feature widgets|status|readout]` opens the
     * settings at that screen (`""` is the category list, an unknown route too). SettingsActivity
     * is not exported, so adb reaches it through here. With the app open, add
     * `--activity-clear-top` so the intent reaches this activity under the settings.
     */
    private fun debugSettings(intent: Intent?) {
        if (!BuildConfig.DEBUG || intent == null || !intent.hasExtra("settings")) return
        val route = Route.parse(intent.getStringExtra("settings"))
        open(SettingsActivity.intent(this, route, Route.feature(intent.getStringExtra("feature"))))
    }

    companion object {
        /** The page to open (a tab name, e.g. `power`), from a widget or the widget notification. */
        const val EXTRA_PAGE = "com.asnidev.sysreadoutmonitor.PAGE"
        const val EXTRA_ANCHOR = "com.asnidev.sysreadoutmonitor.ANCHOR"
        private const val MAX_ANCHOR = 32
    }
}
