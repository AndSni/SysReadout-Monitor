package com.asnidev.sysreadoutmonitor.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.monitor.DnsVpnService
import com.asnidev.sysreadoutmonitor.monitor.NotifListener
import com.asnidev.sysreadoutmonitor.ui.settings.AccessItem
import com.asnidev.sysreadoutmonitor.ui.settings.AccessReader
import com.asnidev.sysreadoutmonitor.ui.settings.AccessRow
import com.asnidev.sysreadoutmonitor.ui.settings.AccessState

/**
 * The grant flows of the pages and the settings, in one place: nothing is asked for until the
 * user taps what needs it. Create it while the activity is created (a field or in onCreate),
 * because it registers the activity result launchers.
 *
 * @param onChanged an answer came back (a dialog, a system screen): read the states again.
 * @param onShizuku the access needs Shizuku: the activity decides (open the app, ask, guide).
 * @param onDnsMonitor switch the DNS monitor on (after Android's VPN consent) or off.
 * @param onNotificationsAnswered the answer to [askNotificationPermission]: true when granted.
 */
class Grants(
    private val activity: ComponentActivity,
    private val onChanged: () -> Unit,
    private val onShizuku: () -> Unit = {},
    private val onDnsMonitor: (Boolean) -> Unit = {},
    private val onNotificationsAnswered: (Boolean) -> Unit = { onChanged() },
) {
    private val permissions = activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        onChanged()
    }

    private val notificationPermission = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onNotificationsAnswered(granted)
    }

    // Android's one-time "allow this VPN?" dialog for the DNS monitor.
    private val vpnConsent = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) onDnsMonitor(true) else onChanged()
    }

    /** The 8 access rows with their states now. */
    fun rows(): List<AccessRow> = AccessReader.rows(activity, asked.toSet())

    /** A page's "tap to grant" line. */
    fun grant(access: Access) {
        when (access) {
            Access.NONE -> Unit
            Access.SHIZUKU -> onShizuku()
            else -> AccessItem.entries.firstOrNull { it.access == access }?.let(::grant)
        }
    }

    /** A settings row's button: the dialog, the system screen, or Android's settings when the dialog is blocked. */
    fun grant(item: AccessItem) {
        when (item) {
            AccessItem.USAGE -> usageAccess()
            AccessItem.NOTIFICATIONS -> notificationAccess()
            AccessItem.POST_NOTIFICATIONS ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runtime(item) else appNotificationSettings()
            else -> runtime(item)
        }
    }

    private fun runtime(item: AccessItem) {
        val wanted = AccessReader.permissions(item)
        if (wanted.isEmpty()) return
        val granted = AccessReader.granted(activity, item)
        val rationale = wanted.any { activity.shouldShowRequestPermissionRationale(it) }
        if (AccessState.blockedForever(item in asked, granted, rationale)) {
            // After two refusals Android stops showing the dialog; only the app's settings can grant it.
            appSettings()
        } else {
            asked += item
            permissions.launch(wanted.toTypedArray())
        }
    }

    /**
     * The notification permission's dialog (Android 13 and newer), whatever its state; the
     * answer goes to [onNotificationsAnswered]. For the status-bar value and the readout.
     */
    fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return onNotificationsAnswered(true)
        asked += AccessItem.POST_NOTIFICATIONS
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun usageAccess() {
        open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    /** Android 11 and newer open SR Monitor's own switch; older ones the list of listeners. */
    fun notificationAccess() {
        val component = ComponentName(activity, NotifListener::class.java).flattenToString()
        val direct = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            open(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component),
            )
        if (!direct) open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    /** Android's page for this app: the place to take a permission back. */
    fun appSettings() {
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
    }

    fun appNotificationSettings() {
        open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))
    }

    /** The settings of one notification channel; the app's notification settings when that screen is missing. */
    fun channelSettings(id: String) {
        val opened = open(
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, id),
        )
        if (!opened) appNotificationSettings()
    }

    /** The DNS monitor: on asks for Android's VPN consent the first time. */
    fun vpn(on: Boolean) {
        if (!on) return onDnsMonitor(false)
        val ask = DnsVpnService.consentIntent(activity)
        if (ask == null) {
            onDnsMonitor(true)
        } else {
            // Some builds have no VPN consent screen; there the monitor just stays off.
            try {
                vpnConsent.launch(ask)
            } catch (_: ActivityNotFoundException) {
                onChanged()
            }
        }
    }

    /** Starts a system screen; false when this phone has none for it. */
    fun open(intent: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    companion object {
        /**
         * The dialogs asked for in this process, by the pages and the settings together:
         * Android's "no rationale" means "never asked" as well as "blocked", and only this
         * tells them apart. Main thread only.
         */
        private val asked = HashSet<AccessItem>()
    }
}
