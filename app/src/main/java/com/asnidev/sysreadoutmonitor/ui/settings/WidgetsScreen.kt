package com.asnidev.sysreadoutmonitor.ui.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.data.SwitchResult
import com.asnidev.sysreadoutmonitor.widget.DigitsWidget
import com.asnidev.sysreadoutmonitor.widget.GaugeWidget
import com.asnidev.sysreadoutmonitor.widget.GraphWidget
import com.asnidev.sysreadoutmonitor.widget.Metric
import com.asnidev.sysreadoutmonitor.widget.MetricGroups
import com.asnidev.sysreadoutmonitor.widget.Placed
import com.asnidev.sysreadoutmonitor.widget.WidgetConfigActivity
import com.asnidev.sysreadoutmonitor.widget.WidgetKind
import com.asnidev.sysreadoutmonitor.widget.WidgetPrefs
import com.asnidev.sysreadoutmonitor.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The texts of the live widgets screen (spec 3.7, 6.7). */
object WidgetsText {
    const val SWITCH = "Live updates"
    const val SWITCH_ON = "Widgets update while on. Uses the background service."
    const val SWITCH_OFF = "Widgets show a message until you switch on."
    const val EMPTY = "No widget placed yet."
    const val HELP = "If your launcher does not support the Add buttons, open its widget list and add \"SR Monitor\". " +
        "A new widget gets the default values. Tap Edit to change it. Remove a widget in your launcher."
    const val NO_NOTIFICATIONS = "Notifications are blocked. The service has no visible notification."

    fun kindTitle(kind: WidgetKind): String = when (kind) {
        WidgetKind.DIGITS -> "Digits"
        WidgetKind.GAUGE -> "Gauge"
        WidgetKind.GRAPH -> "Graph"
    }

    /** "Battery level, Memory used", the text preview until phase 5 draws the real one. */
    fun summary(p: WidgetPrefs): String = Metric.of(p.metrics).joinToString(", ") { MetricGroups.title(it) }
}

/** Live widgets (spec 2.6 category 2, 3.7). Works; plain look. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetsScreen(vm: SettingsViewModel, onConsent: (Feature) -> Unit, onUp: () -> Unit) {
    val context = LocalContext.current
    val prefs = vm.prefs.collectAsState().value
    val widgets by vm.widgets.collectAsState()
    val resumes by vm.resumes.collectAsState()
    val placed = rememberPlaced(widgets, resumes)
    SettingsScaffold(Route.WIDGETS.title, onUp) {
        if (prefs == null) return@SettingsScaffold
        SettingsCard {
            SwitchRow(
                WidgetsText.SWITCH,
                if (prefs.widgetsOn) WidgetsText.SWITCH_ON else WidgetsText.SWITCH_OFF,
                prefs.widgetsOn,
                onChange = { on -> if (vm.setFeature(Feature.WIDGETS, on) is SwitchResult.NeedsConsent) onConsent(Feature.WIDGETS) },
            )
        }
        // Decision D4: widgets alone never ask for the permission; they only say so.
        val notificationsOff = remember(resumes) { !NotificationManagerCompat.from(context).areNotificationsEnabled() }
        if (prefs.widgetsOn && notificationsOff) {
            // A state, not just a note: icon and words.
            Row(Modifier.padding(horizontal = SidePadding, vertical = 8.dp), verticalAlignment = Alignment.Top) {
                StatusWord(ok = false, text = WidgetsText.NO_NOTIFICATIONS)
            }
        }

        SectionHeader("Placed widgets")
        when {
            placed == null -> HelperText("Reading the placed widgets…")
            placed.isEmpty() -> HelperText(WidgetsText.EMPTY)
            else -> SettingsCard {
                placed.forEach { w -> PlacedRow(w, prefs.widgetsOn, onEdit = { edit(context, w.id) }) }
            }
        }

        SectionHeader("Add a widget")
        val canPin = remember { canPin(context) }
        if (canPin) {
            FlowRow(Modifier.padding(horizontal = SidePadding)) {
                WidgetKind.entries.forEach { kind ->
                    OutlinedButton(onClick = { pin(context, kind) }, modifier = Modifier.padding(end = 8.dp).heightIn(min = 48.dp)) {
                        Text("Add ${WidgetsText.kindTitle(kind).lowercase()}")
                    }
                }
            }
        }
        HelperText(WidgetsText.HELP)
    }
}

@Composable
private fun PlacedRow(w: Placed, on: Boolean, onEdit: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = SidePadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(WidgetsText.kindTitle(w.prefs.kind) + if (on) "" else " · Off", style = MaterialTheme.typography.bodyLarge)
            Text(WidgetsText.summary(w.prefs), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        FilledTonalButton(
            onClick = onEdit,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Edit ${WidgetsText.kindTitle(w.prefs.kind).lowercase()} widget" },
        ) { Text("Edit") }
    }
}

/** The placed widgets, read on IO (AppWidgetManager is a binder call); null until read. */
@Composable
fun rememberPlaced(stored: Map<Int, WidgetPrefs>?, resumes: Int): List<Placed>? {
    val context = LocalContext.current
    val placed by produceState<List<Placed>?>(null, stored, resumes) {
        val map = stored ?: return@produceState
        value = withContext(Dispatchers.IO) { Widgets.placed(context, map) }
    }
    return placed
}

private fun edit(context: Context, id: Int) {
    runCatching {
        context.startActivity(Intent(context, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
    }
}

private fun canPin(context: Context): Boolean =
    runCatching { AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported }.getOrDefault(false)

/** The launcher asks the user where to put it. It usually does not open the configure screen: the widget gets the defaults. */
private fun pin(context: Context, kind: WidgetKind) {
    val provider = when (kind) {
        WidgetKind.DIGITS -> DigitsWidget::class.java
        WidgetKind.GAUGE -> GaugeWidget::class.java
        WidgetKind.GRAPH -> GraphWidget::class.java
    }
    runCatching { AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, provider), null, null) }
}
