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
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import java.util.Locale

/** The top level: the 8 categories of spec 2.6, each with an icon and its current state. */
@Composable
fun CategoryList(vm: SettingsViewModel, onOpen: (Route) -> Unit, onUp: () -> Unit) {
    val prefs = vm.prefs.collectAsState().value
    SettingsScaffold(Route.ROOT.title, onUp) {
        // The status card (spec 6.2) comes with the background group in phase 4.
        CategoryRow(Route.DISPLAY.title, prefs?.let(::displaySummary), onClick = { onOpen(Route.DISPLAY) }, icon = Icons.AutoMirrored.Filled.List)
        // The background group (2 to 4) comes in phase 4; access, DNS and the journal in phase 3.
        listOf(
            Route.WIDGETS to Icons.Filled.Home,
            Route.NOTIFICATIONS to Icons.Filled.Notifications,
            Route.BACKGROUND to Icons.Filled.Refresh,
            Route.ACCESS to Icons.Filled.Lock,
            Route.DNS to Icons.Filled.Search,
            Route.JOURNAL to Icons.Filled.DateRange,
        ).forEach { (r, icon) -> CategoryRow(r.title, LATER, onClick = { onOpen(r) }, icon = icon) }
        CategoryRow(Route.ABOUT.title, "Version ${vm.version}", onClick = { onOpen(Route.ABOUT) }, icon = Icons.Filled.Info)
    }
}

/** "12 sp text, refresh every 2 s". */
fun displaySummary(p: MonitorPrefs): String = "${spText(p.textSp)} text, refresh every ${p.intervalSec} s"

/** "12 sp", "12.5 sp". */
fun spText(sp: Float): String = String.format(Locale.US, "%.1f sp", sp).replace(".0 sp", " sp")
