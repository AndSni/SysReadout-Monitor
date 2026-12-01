package com.asnidev.sysreadoutmonitor.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.asnidev.sysreadoutmonitor.monitor.ShizukuBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Permissions and Shizuku (spec 2.6 category 5, mockup 6.6). Works; plain look. The states are
 * read again on every resume (back from Android's settings) and after each answer.
 */
@Composable
fun AccessScreen(vm: SettingsViewModel, onOpen: (Route) -> Unit, onUp: () -> Unit) {
    val grants = LocalGrants.current
    val resumes by vm.resumes.collectAsState()
    val rows = remember(resumes) { grants.rows() }
    SettingsScaffold(Route.ACCESS.title, onUp) {
        SectionHeader("Permissions")
        HelperText("Nothing is asked for until you tap it here or on the page that needs it. ${AccessState.summary(rows)}.")
        rows.forEach { row -> AccessRowView(row, onGrant = { grants.grant(row.item) }) }
        CategoryRow(
            "Take a permission back",
            "Opens Android's settings for SR Monitor",
            onClick = { grants.appSettings() },
            chevron = false,
        )
        ShizukuSection(vm, rows, modifier = Modifier.padding(top = 16.dp))
        CategoryRow("Shizuku setup on its own screen", null, onClick = { onOpen(Route.ACCESS_SHIZUKU) })
    }
}

/** `access/shizuku`: only the card, for the page links ("Set up Shizuku"). */
@Composable
fun ShizukuScreen(vm: SettingsViewModel, onUp: () -> Unit) {
    val grants = LocalGrants.current
    val resumes by vm.resumes.collectAsState()
    val rows = remember(resumes) { grants.rows() }
    SettingsScaffold(Route.ACCESS_SHIZUKU.title, onUp) {
        ShizukuSection(vm, rows)
    }
}

/** The card with the live state; the download page opens only on a tap. */
@Composable
private fun ShizukuSection(vm: SettingsViewModel, rows: List<AccessRow>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val state by vm.shizukuState.collectAsState()
    ShizukuCard(
        state = state,
        isSui = vm.shizukuIsSui,
        accessMissing = specialAccessMissing(rows),
        onAction = { action -> shizukuAction(context, vm, action) },
        modifier = modifier,
    )
}

fun shizukuAction(context: Context, vm: SettingsViewModel, action: ShizukuAction) {
    when (action) {
        ShizukuAction.INSTALL, ShizukuAction.UPDATE -> openUrl(context, ShizukuBridge.DOWNLOAD)
        else -> vm.shizukuAction(action)
    }
}

/** Usage or notification access is missing: step 4 can switch them on through Shizuku. */
fun specialAccessMissing(rows: List<AccessRow>): Boolean =
    rows.any { (it.item == AccessItem.USAGE || it.item == AccessItem.NOTIFICATIONS) && !it.granted }

/**
 * One permission: title, what it is used for and the state word read as one text node ("Usage
 * access, Screen time ..., Not granted"), and a tonal 48 dp button when it is missing. The button
 * names its permission for TalkBack.
 */
@Composable
fun AccessRowView(row: AccessRow, onGrant: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = SidePadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(row.item.title, style = MaterialTheme.typography.bodyLarge)
            Text(row.item.usedFor, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            StatusWord(ok = row.granted, text = row.status, modifier = Modifier.padding(top = 4.dp))
        }
        row.action?.let { action ->
            Spacer(Modifier.width(12.dp))
            FilledTonalButton(
                onClick = onGrant,
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "${action.label}: ${row.item.title}" },
            ) { Text(action.label) }
        }
    }
}

/**
 * [ShizukuBridge.allowedNow] for screens that do not hold the bridge: a binder call, so it runs
 * on IO, never in composition. Null until the first answer; read again on each [resumes].
 */
@Composable
fun rememberShizukuAllowed(resumes: Int): Boolean? {
    val allowed by produceState<Boolean?>(initialValue = null, resumes) {
        value = withContext(Dispatchers.IO) { ShizukuBridge.allowedNow() }
    }
    return allowed
}
