package com.asnidev.sysreadoutmonitor

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.monitor.DnsVpnService
import com.asnidev.sysreadoutmonitor.monitor.NotifListener
import com.asnidev.sysreadoutmonitor.monitor.ShizukuState
import com.asnidev.sysreadoutmonitor.page.ConfAction
import com.asnidev.sysreadoutmonitor.page.ConfDialog
import com.asnidev.sysreadoutmonitor.page.ConfSampler
import com.asnidev.sysreadoutmonitor.page.Page
import com.asnidev.sysreadoutmonitor.term.Tap
import com.asnidev.sysreadoutmonitor.ui.MonitorScreen
import com.asnidev.sysreadoutmonitor.ui.settings.Route
import com.asnidev.sysreadoutmonitor.ui.settings.SettingsActivity
import com.asnidev.sysreadoutmonitor.widget.WidgetConfigActivity
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val vm: MonitorViewModel by viewModels()

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.resumed()
    }

    // Android's one-time "allow this VPN?" dialog for the DNS monitor.
    private val vpnConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) vm.setDnsMonitor(true)
    }

    // Widgets accepted: their notification needs this permission on Android 13+. They run either way.
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.acceptWidgetsConsent()
    }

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
            is Tap.Grant -> grant(tap.access)
            is Tap.Conf -> vm.conf(tap.action)
            is Tap.DnsMonitor -> dnsMonitor(tap.on)
            Tap.AppSettings -> open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            is Tap.Url -> open(Intent(Intent.ACTION_VIEW, Uri.parse(tap.url)))
            is Tap.WidgetsConsent -> if (tap.accept) acceptWidgets() else vm.conf(ConfAction.CloseDialog)
            is Tap.ConfigureWidget -> open(
                Intent(this, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, tap.id),
            )
        }
    }

    private fun acceptWidgets() {
        vm.conf(ConfAction.CloseDialog)
        val ask = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (ask) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.acceptWidgetsConsent()
    }

    private fun dnsMonitor(on: Boolean) {
        if (!on) return vm.setDnsMonitor(false)
        val ask = DnsVpnService.consentIntent(this)
        if (ask == null) {
            vm.setDnsMonitor(true)
        } else {
            // Some builds have no VPN consent screen; there the monitor just stays off.
            try {
                vpnConsent.launch(ask)
            } catch (_: ActivityNotFoundException) {
            }
        }
    }

    /** The same grant flows as the launcher: nothing is asked for until the user taps what needs it. */
    private fun grant(access: Access) {
        when (access) {
            Access.NONE -> Unit
            Access.USAGE -> open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            Access.NOTIFICATIONS -> notificationAccess()
            Access.SHIZUKU -> {
                shizuku()
            }
            else -> runtime(access)
        }
    }

    private fun runtime(access: Access) {
        val permissions = access.permissions
        if (permissions.isEmpty()) return
        // After two refusals Android stops showing the dialog; then only the app's settings can grant it.
        val blocked = access in vm.asked && permissions.none { shouldShowRequestPermissionRationale(it) }
        if (blocked) {
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        } else {
            vm.asked += access
            askPermissions.launch(permissions.toTypedArray())
        }
    }

    private fun notificationAccess() {
        val component = ComponentName(this, NotifListener::class.java).flattenToString()
        val direct = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component))
        if (!direct) open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private fun shizuku() = lifecycleScope.launch {
        val bridge = vm.shizuku
        bridge.refreshNow()
        val guide = { vm.jump(Page.CONF, ConfSampler.SHIZUKU_ANCHOR) }
        when (bridge.state.value) {
            // What Shizuku is and how to set it up, step by step, before sending anyone to a download page.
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
     * `--es widgets on|off` switches the live widgets without the disclaimer, `--es dialog disclaimer|wake_lock`
     * shows a dialog, `--ei widget_interval 5` and `--ez widget_wake_lock true` set those settings.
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
        when (intent.getStringExtra("widgets")) {
            // Without the disclaimer, as before: a consent already given is kept as it is.
            "on" -> if (vm.prefs.value?.consentCurrent == true) vm.setWidgets(true) else vm.acceptWidgetsConsent()
            "off" -> vm.setWidgets(false)
        }
        intent.getStringExtra("dialog")?.let { d -> vm.dialog = ConfDialog.entries.firstOrNull { it.name.equals(d, ignoreCase = true) } }
        if (intent.hasExtra("widget_interval")) {
            val sec = intent.getIntExtra("widget_interval", 2)
            if (sec in MonitorPrefs.WIDGET_INTERVALS) vm.update { it.copy(widgetIntervalSec = sec) }
        }
        if (intent.hasExtra("widget_wake_lock")) vm.update { it.copy(widgetWakeLock = intent.getBooleanExtra("widget_wake_lock", false)) }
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
