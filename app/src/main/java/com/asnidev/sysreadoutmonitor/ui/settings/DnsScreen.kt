package com.asnidev.sysreadoutmonitor.ui.settings

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.asnidev.sysreadoutmonitor.monitor.ShizukuState

/** The DNS monitor's state in words (spec 2.6 category 6). Pure. */
enum class DnsState(val text: String, val summary: String) {
    OFF("Off", "off"),
    RUNNING("On and running", "on"),
    NOT_RUNNING("Switched on, not running. Another VPN may have taken over.", "on, not running"),
    ;

    companion object {
        fun of(switchedOn: Boolean, running: Boolean): DnsState = when {
            !switchedOn -> OFF
            running -> RUNNING
            else -> NOT_RUNNING
        }
    }
}

/** DNS and names (spec 2.6 category 6). Works; plain look. */
@Composable
fun DnsScreen(vm: SettingsViewModel, onOpen: (Route) -> Unit, onUp: () -> Unit) {
    val grants = LocalGrants.current
    val context = LocalContext.current
    val prefs = vm.prefs.collectAsState().value
    val running by vm.dnsRunning.collectAsState()
    val shizuku by vm.shizukuState.collectAsState()
    val resumes by vm.resumes.collectAsState()
    val privateDns = remember(resumes) { privateDnsBlocks(context) }
    SettingsScaffold(Route.DNS.title, onUp) {
        if (prefs == null) return@SettingsScaffold
        SectionHeader("DNS monitor")
        // On: Android's VPN consent first (once), then the service starts.
        SwitchRow("DNS monitor", "Shows which app looks up which server name.", prefs.dnsVpn, onChange = { grants.vpn(it) })
        val state = DnsState.of(prefs.dnsVpn, running)
        // The switch says off; a state word only for on (running, or not running and why).
        if (state != DnsState.OFF) {
            StatusWord(ok = state == DnsState.RUNNING, text = state.text, modifier = Modifier.padding(horizontal = SidePadding))
        }
        if (privateDns) {
            HelperText(
                "Private DNS is set to a specific provider, so Android sends lookups there and the monitor sees none. " +
                    "Set it to Automatic or Off to use the monitor.",
            )
            FilledTonalButton(
                onClick = { grants.open(Intent(Settings.ACTION_WIRELESS_SETTINGS)) },
                modifier = Modifier.padding(horizontal = SidePadding).heightIn(min = 48.dp),
            ) { Text("Open Android network settings") }
        }
        ExpandCard("What this does", Modifier.padding(top = 8.dp)) {
            WHAT_IT_DOES.forEachIndexed { i, fact ->
                Text(
                    "${i + 1}. $fact",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = SidePadding, end = SidePadding, bottom = 12.dp),
                )
            }
        }

        SectionHeader("Names")
        SwitchRow(
            "Look up server names",
            "For connections the DNS monitor did not see. Uses Shizuku.",
            prefs.resolveHosts,
            onChange = { on -> vm.update { it.copy(resolveHosts = on) } },
        )
        val known = shizuku
        if (known == null) {
            HelperText("Shizuku: ${ShizukuSteps.CHECKING.lowercase()}")
        } else if (known != ShizukuState.READY) {
            HelperText("Needs Shizuku: ${ShizukuSteps.statusWord(known, isSui = false).lowercase()}.")
            TextButton(onClick = { onOpen(Route.ACCESS_SHIZUKU) }, modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) {
                Text("Set up Shizuku")
            }
        }
    }
}

/** Private DNS with a named provider: Android sends lookups past the monitor (the conf page's check). */
fun privateDnsBlocks(context: Context): Boolean =
    Settings.Global.getString(context.contentResolver, "private_dns_mode") == "hostname"

private val WHAT_IT_DOES = listOf(
    "It is a local VPN that routes only DNS lookups.",
    "It passes each lookup on unchanged to your network's DNS server and sends nothing elsewhere.",
    "Android allows one VPN at a time. Apps with their own encrypted DNS bypass it.",
)
