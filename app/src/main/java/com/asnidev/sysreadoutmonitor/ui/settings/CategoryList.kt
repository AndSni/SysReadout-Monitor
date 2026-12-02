package com.asnidev.sysreadoutmonitor.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.widget.Background
import com.asnidev.sysreadoutmonitor.widget.ServiceStatus
import java.util.Locale

/** The top level: the 8 categories of spec 2.6, each with an icon and its current state. */
@Composable
fun CategoryList(vm: SettingsViewModel, onOpen: (Route) -> Unit, onUp: () -> Unit) {
    val prefs = vm.prefs.collectAsState().value
    val running by vm.serviceRunning.collectAsState()
    val widgets by vm.widgets.collectAsState()
    val resumes by vm.resumes.collectAsState()
    val placed = rememberPlaced(widgets, resumes)
    // A notification the user swiped away (phase 6 sets it): say so once, then forget it.
    val dismissed = prefs?.dismissedNotice.orEmpty()
    LaunchedEffect(dismissed) {
        dismissedText(dismissed)?.let { text ->
            vm.showNotice(Notice(text))
            vm.update { it.copy(dismissedNotice = "") }
        }
    }
    SettingsScaffold(Route.ROOT.title, onUp) {
        val status = prefs?.let { Background.status(it, running) }
        // Spec 6.2: only when a feature is on with the consent and the service does not run.
        if (status == ServiceStatus.NOT_RUNNING) StatusCard(BackgroundText.NOT_RUNNING_CARD, "Start now") { vm.startService() }
        CategoryRow(Route.DISPLAY.title, prefs?.let(::displaySummary), onClick = { onOpen(Route.DISPLAY) }, icon = Icons.AutoMirrored.Filled.List)
        CategoryRow(
            Route.WIDGETS.title,
            prefs?.let { p -> (if (p.widgetsOn) "On" else "Off") + (placed?.let { " · ${placedText(it.size)}" } ?: "") },
            onClick = { onOpen(Route.WIDGETS) },
            icon = Icons.Filled.Home,
        )
        CategoryRow(
            Route.NOTIFICATIONS.title,
            prefs?.let(::notificationsSummary),
            onClick = { onOpen(Route.NOTIFICATIONS) },
            icon = Icons.Filled.Notifications,
        )
        CategoryRow(
            Route.BACKGROUND.title,
            prefs?.let { p -> BackgroundText.summary(Background.status(p, running), p.widgetIntervalSec) },
            onClick = { onOpen(Route.BACKGROUND) },
            icon = Icons.Filled.Refresh,
        )
        val grants = LocalGrants.current
        val dnsRunning by vm.dnsRunning.collectAsState()
        // The rows again on each resume; the Shizuku binder check on IO (no bridge for the list).
        val granted = remember(resumes) { AccessState.summary(grants.rows()) }
        val shizukuAllowed = rememberShizukuAllowed(resumes)
        val access = granted + when (shizukuAllowed) {
            null -> ""
            true -> " · Shizuku connected"
            false -> " · Shizuku not connected"
        }
        CategoryRow(Route.ACCESS.title, access, onClick = { onOpen(Route.ACCESS) }, icon = Icons.Filled.Lock)
        CategoryRow(
            Route.DNS.title,
            prefs?.let { "DNS monitor " + DnsState.of(it.dnsVpn, dnsRunning).summary },
            onClick = { onOpen(Route.DNS) },
            icon = Icons.Filled.Search,
        )
        CategoryRow(
            Route.JOURNAL.title,
            prefs?.let { "${JournalSource.countOn(it)} of ${JournalSource.TOTAL} sources on" },
            onClick = { onOpen(Route.JOURNAL) },
            icon = Icons.Filled.DateRange,
        )
        CategoryRow(Route.ABOUT.title, "Version ${vm.version}", onClick = { onOpen(Route.ABOUT) }, icon = Icons.Filled.Info)
    }
}

/** "3 widgets placed". */
fun placedText(n: Int): String = when (n) {
    0 -> "no widget placed"
    1 -> "1 widget placed"
    else -> "$n widgets placed"
}

/** The snackbar for a notification the user swiped away (`dismissedNotice`); null for none. */
fun dismissedText(notice: String): String? = when (notice) {
    "status" -> "You swiped the status-bar value away, so it is off."
    "readout" -> "You swiped the permanent readout away, so it is off."
    Background.NOTICE_BLOCKED -> "Notifications are blocked, so the status-bar value and the readout are off."
    else -> null
}

/** "Status-bar value on · Readout off" (spec 6.2). */
fun notificationsSummary(p: MonitorPrefs): String =
    "Status-bar value " + (if (p.statusOn && p.backgroundAccepted) "on" else "off") +
        " · Readout " + (if (p.readoutOn && p.backgroundAccepted) "on" else "off")

/** "12 sp text, refresh every 2 s". */
fun displaySummary(p: MonitorPrefs): String = "${spText(p.textSp)} text, refresh every ${p.intervalSec} s"

/** "12 sp", "12.5 sp". */
fun spText(sp: Float): String = String.format(Locale.US, "%.1f sp", sp).replace(".0 sp", " sp")
