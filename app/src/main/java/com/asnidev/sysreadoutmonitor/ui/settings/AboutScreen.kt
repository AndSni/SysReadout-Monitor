package com.asnidev.sysreadoutmonitor.ui.settings

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** About (spec 2.6 category 8). Links open only when tapped; nothing here loads from the network. */
@Composable
fun AboutScreen(vm: SettingsViewModel, onOpen: (Route) -> Unit, onUp: () -> Unit) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    SettingsScaffold(Route.ABOUT.title, onUp, snackbar) {
        InfoRow("Version", vm.version)
        InfoRow("Licence", "GPL-3.0-only, free software")
        LinkRow("Forked from SysReadout Launcher", About.UPSTREAM, onClick = { openUrl(context, About.UPSTREAM) })
        CategoryRow("Font licence", "Hack 3.003 (MIT + Bitstream Vera)", onClick = { onOpen(Route.ABOUT_FONT) })
        InfoRow("Libraries", "Shizuku API (MIT); AndroidX and Kotlin (Apache-2.0)")
        LinkRow("Manual", About.MANUAL, onClick = { openUrl(context, About.MANUAL) })
        LinkRow("Source code and issues", About.REPO, onClick = { openUrl(context, About.REPO) })
        SectionHeader("What is new in ${vm.version}")
        Text(
            About.WHATS_NEW,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = SidePadding, vertical = 4.dp),
        )
        SectionHeader("Privacy")
        Text(
            "Nothing leaves the phone.",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = SidePadding),
        )
        Text(
            About.PRIVACY,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = SidePadding, vertical = 4.dp),
        )
        SectionHeader("Support")
        LinkRow("Support the developer on Ko-fi", About.KOFI, onClick = { openUrl(context, About.KOFI) })
        CategoryRow(
            "Copy settings as text",
            "For a bug report. No personal data.",
            chevron = false,
            onClick = {
                val text = vm.settingsText() ?: return@CategoryRow
                copy(context, text)
                // Android 13 and newer confirm a copy themselves; older versions show nothing, so say it here.
                scope.launch { snackbar.showSnackbar("Settings copied") }
            },
        )
    }
}

/** The Hack licence text from the assets (spec: About › Font licence). */
@Composable
fun FontLicenceScreen(onUp: () -> Unit) {
    val context = LocalContext.current
    val text by produceState("") {
        value = withContext(Dispatchers.IO) {
            runCatching { context.assets.open(About.HACK_LICENCE).bufferedReader().use { it.readText() } }
                .getOrDefault("Licence text missing.")
        }
    }
    SettingsScaffold(Route.ABOUT_FONT.title, onUp) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(SidePadding, 8.dp))
    }
}

object About {
    const val UPSTREAM = "https://github.com/AndSni/SysReadout-Launcher"
    const val MANUAL = "https://github.com/AndSni/SysReadout-Monitor/blob/main/docs/MANUAL.md"
    const val REPO = "https://github.com/AndSni/SysReadout-Monitor"
    const val KOFI = "https://ko-fi.com/asnidev"
    const val HACK_LICENCE = "licenses/Hack-LICENSE.md"

    const val WHATS_NEW = "Live home-screen widgets: digits, gauge and graph, with 24 hours of history. " +
        "A status-bar value and a permanent readout notification, each optional. " +
        "Settings are now native Android screens, opened with the gear icon. " +
        "One consent covers all background features. They are all off until you switch them on."

    /** MANUAL section 12. */
    const val PRIVACY = "No ads, no analytics, no tracking, no accounts. Everything is read on the phone and kept " +
        "in memory while the app runs; only your settings are stored, and, while widgets are on, 24 hours of " +
        "the widgets' values (on the phone only, never backed up). Nothing is sent anywhere. The only network " +
        "use is the optional DNS monitor passing your apps' own lookups on to the DNS server your network " +
        "names, and optional reverse-DNS lookups of connection addresses."
}

/** Opens a web page only when the user taps the link. */
fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
    }
}

private fun copy(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("SR Monitor settings", text))
}
