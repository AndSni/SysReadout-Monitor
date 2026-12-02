package com.asnidev.sysreadoutmonitor.ui.settings

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.widget.Background
import com.asnidev.sysreadoutmonitor.widget.ServiceStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** The texts of Background activity (spec 2.6 category 4, 6.7). Pure. */
object BackgroundText {
    fun status(s: ServiceStatus, intervalSec: Int): String = when (s) {
        ServiceStatus.OFF -> "Off. Switch on a feature to start."
        ServiceStatus.RUNNING -> "Running · every $intervalSec s"
        ServiceStatus.NOT_RUNNING -> "Switched on, not running"
    }

    /** The category list's supporting text. */
    fun summary(s: ServiceStatus, intervalSec: Int): String = when (s) {
        ServiceStatus.OFF -> "Off"
        ServiceStatus.RUNNING -> "Running · every $intervalSec s"
        ServiceStatus.NOT_RUNNING -> "Switched on, not running"
    }

    const val NOT_RUNNING_CARD = "Background activity is switched on but not running."
    const val WAKE_LOCK_ON = "Wakes the phone each minute. Costs battery."
    const val OEM = "Some phones stop background apps. SR Monitor cannot change this. On Xiaomi, Oppo, Realme, Vivo, " +
        "Huawei and Samsung phones, these settings help: autostart on, battery \"No restrictions\", and \"Lock\" the " +
        "app in the recent apps."
    const val OEM_LINK = "https://dontkillmyapp.com"
    const val WITHDRAW = "Switch off everything and withdraw consent"
    const val WITHDRAW_TEXT = "All background features go off and the service stops. The consent screen shows again at the " +
        "next switch-on. The history and the widget settings stay."
    const val DELETE_TEXT = "The 24 hours of history on this phone are deleted. The graphs start empty."
}

/** Background activity (spec 2.6 category 4). Works; plain look. */
@Composable
fun BackgroundScreen(vm: SettingsViewModel, onUp: () -> Unit) {
    val context = LocalContext.current
    val grants = LocalGrants.current
    val prefs = vm.prefs.collectAsState().value
    val running by vm.serviceRunning.collectAsState()
    val resumes by vm.resumes.collectAsState()
    val unrestricted = remember(resumes) { unrestricted(context) }
    val historyBytes by produceState<Long?>(null, resumes) {
        value = withContext(Dispatchers.IO) { Background.historyBytes(context) }
    }
    var wakeLockDialog by rememberSaveable { mutableStateOf(false) }
    var deleteDialog by rememberSaveable { mutableStateOf(false) }
    var withdrawDialog by rememberSaveable { mutableStateOf(false) }
    SettingsScaffold(Route.BACKGROUND.title, onUp) {
        if (prefs == null) return@SettingsScaffold
        val status = Background.status(prefs, running)
        if (status == ServiceStatus.NOT_RUNNING) {
            StatusCard(BackgroundText.status(status, prefs.widgetIntervalSec), "Start now") { vm.startService() }
        } else {
            StatusWord(
                ok = status == ServiceStatus.RUNNING,
                text = BackgroundText.status(status, prefs.widgetIntervalSec),
                modifier = Modifier.padding(horizontal = SidePadding, vertical = 12.dp),
            )
        }
        val on = Background.featuresOn(prefs)
        HelperText(
            if (on.isEmpty()) "Uses the service: nothing is switched on."
            else "Uses the service: " + on.joinToString(" · ") { Background.title(it) },
        )

        SegmentedRow(
            "Update interval",
            MonitorPrefs.WIDGET_INTERVALS,
            prefs.widgetIntervalSec,
            label = { "$it s" },
            onSelect = { sec -> vm.update { it.copy(widgetIntervalSec = sec) } },
        )
        HelperText("While the screen is on. With the screen off: one history sample a minute. For all background features.")

        SettingsCard {
            SwitchRow(
                "Wake the phone each minute to record history",
                if (prefs.widgetWakeLock) BackgroundText.WAKE_LOCK_ON else null,
                prefs.widgetWakeLock,
                onChange = { v -> if (v) wakeLockDialog = true else vm.update { it.copy(widgetWakeLock = false) } },
            )
        }

        SectionHeader("Battery and reliability")
        SettingsCard {
            InfoRow("Battery use", Background.BATTERY_COST.removePrefix("Battery use: ").replaceFirstChar { it.uppercase() })
            CategoryRow(
                "Unrestricted battery use",
                if (unrestricted) "Unrestricted" else "Restricted. Android may stop the service.",
                onClick = { grants.open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
            )
        }
        ExpandCard("If your phone stops the app") {
            HelperText(BackgroundText.OEM)
            TextButton(onClick = { openUrl(context, BackgroundText.OEM_LINK) }, modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
                Text("Open dontkillmyapp.com")
            }
        }

        SectionHeader("Data")
        SettingsCard {
            InfoRow("History", "24 hours, ${historyBytes?.let { Formatter.formatShortFileSize(context, it) } ?: "…"}, on this phone only")
        }
        TextButton(onClick = { deleteDialog = true }, modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) { Text("Delete history") }

        SectionHeader("Consent")
        SettingsCard {
            InfoRow(
                "Background consent",
                when {
                    !prefs.backgroundAccepted -> "Not given"
                    prefs.consentAcceptedMs > 0 -> "Accepted on " + DateFormat.getDateInstance().format(Date(prefs.consentAcceptedMs))
                    else -> "Accepted"
                },
            )
        }
        if (prefs.backgroundAccepted) {
            FilledTonalButton(onClick = { withdrawDialog = true }, modifier = Modifier.padding(horizontal = SidePadding).heightIn(min = 48.dp)) {
                Text(BackgroundText.WITHDRAW)
            }
        }
    }

    if (wakeLockDialog) {
        Confirm("Wake lock: battery warning", Background.WAKE_LOCK_TEXT, "Switch on", onDismiss = { wakeLockDialog = false }) {
            vm.update { it.copy(widgetWakeLock = true) }
        }
    }
    if (deleteDialog) {
        Confirm("Delete history?", BackgroundText.DELETE_TEXT, "Delete", onDismiss = { deleteDialog = false }) { vm.clearHistory() }
    }
    if (withdrawDialog) {
        Confirm("Withdraw consent?", BackgroundText.WITHDRAW_TEXT, "Withdraw", onDismiss = { withdrawDialog = false }) { vm.withdraw() }
    }
}

/** A confirm dialog: the cost in the text, the action as the confirm button, Cancel changes nothing. */
@Composable
fun Confirm(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            FilterObscuredTouches()
            Text(text)
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } },
    )
}

fun unrestricted(context: Context): Boolean =
    runCatching { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) }
        .getOrDefault(false)
