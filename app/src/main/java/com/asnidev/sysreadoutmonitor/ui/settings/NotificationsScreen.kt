package com.asnidev.sysreadoutmonitor.ui.settings

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.ReadoutLock
import com.asnidev.sysreadoutmonitor.data.SwitchResult
import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.ui.Grants
import com.asnidev.sysreadoutmonitor.widget.Metric
import com.asnidev.sysreadoutmonitor.widget.MetricGroups
import com.asnidev.sysreadoutmonitor.widget.WidgetService

/** The texts of the readout card (spec 4.5). Pure. */
object ReadoutText {
    const val SWITCH = "Permanent readout"
    const val SWITCH_SUMMARY = "Show chosen values in a notification."
    const val LOCK_NOTE = "Android's own setting for sensitive notifications can hide more."
    const val BLOCKED = "Notifications are blocked"

    fun lock(l: ReadoutLock): String = when (l) {
        ReadoutLock.HIDE -> "Hide"
        ReadoutLock.NO_VALUES -> "Phone setting decides"
        ReadoutLock.SHOW -> "Show values"
    }

    /**
     * The supporting line of a lock-screen choice. "Phone setting decides" is VISIBILITY_PRIVATE
     * with a public version: the values do show when the phone shows all notification content.
     */
    fun lockNote(l: ReadoutLock): String? = when (l) {
        ReadoutLock.NO_VALUES -> "Values show unless your phone hides sensitive notification content."
        else -> null
    }

    /** "Battery level, Memory used, CPU load". */
    fun values(ids: List<String>): String =
        Metric.of(ids).joinToString(", ") { MetricGroups.title(it) }.ifEmpty { "None" }
}

/**
 * Notifications (spec 4.5, 6.4), phase-4 part: the permanent readout card. The status-bar
 * value card comes in phase 6. Works; plain look.
 */
@Composable
fun NotificationsScreen(vm: SettingsViewModel, onOpen: (Route) -> Unit, onConsent: (Feature) -> Unit, onUp: () -> Unit) {
    val context = LocalContext.current
    val grants = LocalGrants.current
    val prefs = vm.prefs.collectAsState().value
    val resumes by vm.resumes.collectAsState()
    val enabled = remember(resumes) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    SettingsScaffold(Route.NOTIFICATIONS.title, onUp) {
        if (prefs == null) return@SettingsScaffold
        if (!enabled) {
            Row(Modifier.padding(horizontal = SidePadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusWord(ok = false, text = ReadoutText.BLOCKED, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { allowNotifications(grants) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Allow") }
            }
        }
        SettingsCard(Modifier.padding(top = 8.dp)) {
            val on = prefs.readoutOn && prefs.backgroundAccepted
            SwitchRow(ReadoutText.SWITCH, ReadoutText.SWITCH_SUMMARY, on, onChange = { v -> switchFeature(vm, grants, Feature.READOUT, v, onConsent) })
            CategoryRow("Values", ReadoutText.values(prefs.notifyMetrics), onClick = { onOpen(Route.NOTIFICATIONS_READOUT_VALUES) })
            Text(
                "Lock screen",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = SidePadding, end = SidePadding, top = 16.dp, bottom = 4.dp).semantics { heading() },
            )
            Column(Modifier.selectableGroup()) {
                ReadoutLock.entries.forEach { l ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(prefs.readoutLock == l, role = Role.RadioButton) { vm.update { it.copy(readoutLock = l) } }
                            .padding(horizontal = SidePadding),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = prefs.readoutLock == l, onClick = null)
                        Column(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp)) {
                            Text(ReadoutText.lock(l), style = MaterialTheme.typography.bodyLarge)
                            ReadoutText.lockNote(l)?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            HelperText(ReadoutText.LOCK_NOTE)
            CategoryRow("Android notification settings", null, onClick = { grants.channelSettings(WidgetService.CHANNEL) })
        }
    }
}

/**
 * A background feature's switch on a settings screen: without the consent, the consent screen;
 * on with it, and a notification feature on Android 13 and newer, the notification permission.
 */
fun switchFeature(vm: SettingsViewModel, grants: Grants, f: Feature, on: Boolean, onConsent: (Feature) -> Unit) {
    when (vm.setFeature(f, on)) {
        is SwitchResult.NeedsConsent -> onConsent(f)
        is SwitchResult.Applied -> if (on && vm.needsNotificationPermission(f)) {
            vm.waitForNotifications(f)
            grants.askNotificationPermission()
        }
    }
}

/** "Allow" on the blocked line: the dialog on Android 13 and newer, else the app's notification settings. */
private fun allowNotifications(grants: Grants) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) grants.grant(AccessItem.POST_NOTIFICATIONS) else grants.appNotificationSettings()
}

/** `notifications/readout/values`: the readout's values picker (up to [MonitorPrefs.MAX_NOTIFY]). */
@Composable
fun ReadoutValuesScreen(vm: SettingsViewModel, onOpen: (Route) -> Unit, onUp: () -> Unit) {
    val grants = LocalGrants.current
    val prefs = vm.prefs.collectAsState().value
    val resumes by vm.resumes.collectAsState()
    val rows = remember(resumes) { grants.rows() }
    val shizukuAllowed = rememberShizukuAllowed(resumes)
    SettingsScaffold(Route.NOTIFICATIONS_READOUT_VALUES.title, onUp) {
        if (prefs == null) return@SettingsScaffold
        ValuesPickerList(
            selected = Metric.of(prefs.notifyMetrics).map { it.id },
            max = MonitorPrefs.MAX_NOTIFY,
            onChange = { ids -> vm.update { it.copy(notifyMetrics = ids) } },
            missing = { m -> missing(m, rows, shizukuAllowed) },
            onFix = { need -> if (need == Access.SHIZUKU) onOpen(Route.ACCESS_SHIZUKU) else grants.grant(need) },
        )
    }
}

/** What [m] needs and does not have now; Shizuku counts as missing only once the check said so. */
fun missing(m: Metric, rows: List<AccessRow>, shizukuAllowed: Boolean?): Access? {
    val need = MetricGroups.needs(m) ?: return null
    return when (need) {
        Access.SHIZUKU -> need.takeIf { shizukuAllowed == false }
        else -> need.takeIf { rows.firstOrNull { r -> r.item.access == need }?.granted == false }
    }
}
