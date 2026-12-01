package com.asnidev.sysreadoutmonitor.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.page.Setting

/** A journal source switch: its title and what it needs that may be missing. */
enum class JournalSource(val setting: Setting, val title: String, val needs: Need) {
    SYSTEM(Setting.SYSTEM, "System events", Need.NOTHING),
    APPS(Setting.APPS, "App switches", Need.NOTHING),
    SERVICES(Setting.SERVICES, "Services", Need.NOTHING),
    SCREEN(Setting.SCREEN, "Screen and lock", Need.NOTHING),
    PROCS(Setting.PROCS, "Processes", Need.SHIZUKU),
    CONNS(Setting.CONNS, "Connections", Need.SHIZUKU),
    DNS(Setting.DNS, "DNS lookups", Need.DNS_MONITOR),
    NOTIFICATIONS(Setting.NOTIFICATIONS, "Notifications", Need.NOTIFICATION_ACCESS),
    ;

    enum class Need { NOTHING, SHIZUKU, DNS_MONITOR, NOTIFICATION_ACCESS }

    companion object {
        /** Sources on, with logcat ("9 sources on" in spec 2.6). */
        fun countOn(p: MonitorPrefs): Int = entries.count { it.setting.get(p) } + if (p.evLogcat) 1 else 0
        const val TOTAL = 9
    }
}

/**
 * Event journal (spec 2.6 category 7). Works; plain look. A switch whose need is missing stays
 * enabled and shows a state line and a button (spec: do not hide it).
 */
@Composable
fun JournalScreen(vm: SettingsViewModel, onOpen: (Route) -> Unit, onUp: () -> Unit) {
    val grants = LocalGrants.current
    val prefs = vm.prefs.collectAsState().value
    val dnsRunning by vm.dnsRunning.collectAsState()
    val resumes by vm.resumes.collectAsState()
    val rows = remember(resumes) { grants.rows() }
    // The binder alone, on IO: no listeners and no helper for this screen. Null (not known yet)
    // shows no "Needs Shizuku" line, so the first frame never claims it is missing.
    val shizukuMissing = rememberShizukuAllowed(resumes) == false
    val notifAccess = rows.first { it.item == AccessItem.NOTIFICATIONS }.granted
    SettingsScaffold(Route.JOURNAL.title, onUp) {
        if (prefs == null) return@SettingsScaffold
        HelperText("Choose which events the journal page shows.")
        SectionHeader("Event sources")
        SettingsCard {
            JournalSource.entries.forEach { source ->
                val on = source.setting.get(prefs)
                SwitchRow(source.title, null, on, onChange = { v -> vm.update { source.setting.set(it, v) } })
                if (!on) return@forEach
                when (source.needs) {
                    JournalSource.Need.SHIZUKU -> if (shizukuMissing) {
                        Needs("Needs Shizuku", "Set up") { onOpen(Route.ACCESS_SHIZUKU) }
                    }
                    JournalSource.Need.DNS_MONITOR -> if (!dnsRunning) {
                        Needs("Needs DNS monitor", "DNS settings") { onOpen(Route.DNS) }
                    }
                    JournalSource.Need.NOTIFICATION_ACCESS -> if (!notifAccess) {
                        Needs("Needs notification access", "Grant", tonal = true) { grants.grant(AccessItem.NOTIFICATIONS) }
                    }
                    JournalSource.Need.NOTHING -> Unit
                }
            }
        }
        SectionHeader("Logcat")
        SettingsCard {
            SwitchRow("Logcat events", "Errors from the system log. Uses Shizuku.", prefs.evLogcat, onChange = { v ->
                vm.update { it.copy(evLogcat = v) }
            })
            if (prefs.evLogcat && shizukuMissing) Needs("Needs Shizuku", "Set up") { onOpen(Route.ACCESS_SHIZUKU) }
            SwitchRow(
                "Include warnings",
                null,
                prefs.logcatWarnings,
                onChange = { v -> vm.update { it.copy(logcatWarnings = v) } },
                enabled = prefs.evLogcat,
            )
        }
        SectionHeader("Privacy")
        SettingsCard {
            SwitchRow(
                "Show notification titles",
                "Titles can be private. They stay in memory only.",
                prefs.notifTitles,
                onChange = { v -> vm.update { it.copy(notifTitles = v) } },
            )
        }
    }
}

/** The inline state line and its button under a switch. */
@Composable
private fun Needs(text: String, button: String, tonal: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.padding(start = SidePadding, end = SidePadding, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusWord(ok = false, text = text, modifier = Modifier.weight(1f))
        if (tonal) {
            FilledTonalButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(button) }
        } else {
            TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(button) }
        }
    }
}
