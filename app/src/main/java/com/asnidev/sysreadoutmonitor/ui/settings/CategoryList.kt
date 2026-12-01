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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import java.util.Locale

/** The top level: the 8 categories of spec 2.6, each with an icon and its current state. */
@Composable
fun CategoryList(vm: SettingsViewModel, onOpen: (Route) -> Unit, onUp: () -> Unit) {
    val prefs = vm.prefs.collectAsState().value
    SettingsScaffold(Route.ROOT.title, onUp) {
        // The status card (spec 6.2) comes with the background group in phase 4.
        CategoryRow(Route.DISPLAY.title, prefs?.let(::displaySummary), onClick = { onOpen(Route.DISPLAY) }, icon = Icons.AutoMirrored.Filled.List)
        // The background group (2 to 4) comes in phase 4.
        listOf(
            Route.WIDGETS to Icons.Filled.Home,
            Route.NOTIFICATIONS to Icons.Filled.Notifications,
            Route.BACKGROUND to Icons.Filled.Refresh,
        ).forEach { (r, icon) -> CategoryRow(r.title, LATER, onClick = { onOpen(r) }, icon = icon) }
        val grants = LocalGrants.current
        val resumes by vm.resumes.collectAsState()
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

/** "12 sp text, refresh every 2 s". */
fun displaySummary(p: MonitorPrefs): String = "${spText(p.textSp)} text, refresh every ${p.intervalSec} s"

/** "12 sp", "12.5 sp". */
fun spText(sp: Float): String = String.format(Locale.US, "%.1f sp", sp).replace(".0 sp", " sp")
