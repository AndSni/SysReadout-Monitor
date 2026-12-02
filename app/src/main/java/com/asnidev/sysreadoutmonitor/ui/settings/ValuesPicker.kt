package com.asnidev.sysreadoutmonitor.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.widget.Metric
import com.asnidev.sysreadoutmonitor.widget.MetricGroups

/**
 * The rules of a values list (readout: up to 6; widgets in phase 5: 6, 2 or 1). Pure. Ids are
 * metric ids in display order; [min] values always stay chosen.
 */
object ValuesPicker {

    /**
     * Adds or removes [id]. Full (and [max] above 1): nothing changes. A single choice
     * ([max] = 1, the gauge) replaces the chosen value. The last [min] values cannot be removed.
     */
    fun toggle(selected: List<String>, id: String, max: Int, min: Int = 1): List<String> = when {
        id in selected -> if (selected.size <= min) selected else selected - id
        max == 1 -> listOf(id)
        selected.size >= max -> selected
        else -> selected + id
    }

    fun moveUp(selected: List<String>, id: String): List<String> = move(selected, id, -1)

    fun moveDown(selected: List<String>, id: String): List<String> = move(selected, id, 1)

    private fun move(selected: List<String>, id: String, delta: Int): List<String> {
        val from = selected.indexOf(id)
        val to = from + delta
        if (from < 0 || to !in selected.indices) return selected
        return selected.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Why the checkbox of [id] is disabled; null when it can change. */
    fun disabledReason(selected: List<String>, id: String, max: Int, min: Int = 1): String? = when {
        id !in selected && max > 1 && selected.size >= max -> "The maximum of $max values is reached."
        id in selected && selected.size <= min -> if (min == 1) "At least one value must stay." else "At least $min values must stay."
        else -> null
    }

    /** "Selected (3 of 6)". */
    fun header(selected: List<String>, max: Int): String = "Selected (${selected.size} of $max)"

    /** One value only (the gauge): radio rows, no order block. */
    fun singleChoice(max: Int): Boolean = max == 1

    /** "6 of 6. Remove one to add another." when the list is full (spec 3.3); null otherwise and for a single choice. */
    fun limitText(selected: List<String>, max: Int): String? =
        if (!singleChoice(max) && selected.size >= max) "$max of $max. Remove one to add another." else null
}

/**
 * The picker (spec 4.5 "Values", 3.3): the chosen values with Move up and Move down, then
 * every value by group with a checkbox (a radio button when [max] is 1: the gauge) and, for one that needs something missing, a state
 * line and a button. Plain look; the ui-ux-designer styles it.
 *
 * @param missing what a value needs that is not there now (from [MetricGroups.needs]); null when nothing is missing.
 * @param onFix the button of that state line (grant, set up Shizuku).
 */
@Composable
fun ValuesPickerList(
    selected: List<String>,
    max: Int,
    onChange: (List<String>) -> Unit,
    missing: (Metric) -> Access?,
    onFix: (Access) -> Unit,
    min: Int = 1,
) {
    val single = ValuesPicker.singleChoice(max)
    if (!single) {
        SectionHeader(ValuesPicker.header(selected, max))
        SettingsCard {
            Metric.of(selected).forEachIndexed { i, m ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = SidePadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}. ${MetricGroups.title(m)}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onChange(ValuesPicker.moveUp(selected, m.id)) }, enabled = i > 0) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move ${MetricGroups.title(m)} up")
                    }
                    IconButton(onClick = { onChange(ValuesPicker.moveDown(selected, m.id)) }, enabled = i < selected.lastIndex) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move ${MetricGroups.title(m)} down")
                    }
                }
            }
        }
        ValuesPicker.limitText(selected, max)?.let { HelperText(it) }
    }
    MetricGroups.grouped().forEach { (group, metrics) ->
        SectionHeader(group.title)
        SettingsCard {
            metrics.forEach { m ->
                val checked = m.id in selected
                val reason = ValuesPicker.disabledReason(selected, m.id, max, min)
                val change = { onChange(ValuesPicker.toggle(selected, m.id, max, min)) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .then(
                            if (single) {
                                Modifier.selectable(checked, role = Role.RadioButton, onClick = change)
                            } else {
                                Modifier.toggleable(checked, enabled = reason == null, role = Role.Checkbox) { change() }
                            },
                        )
                        .padding(horizontal = SidePadding, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (single) RadioButton(selected = checked, onClick = null) else Checkbox(checked = checked, onCheckedChange = null, enabled = reason == null)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(MetricGroups.title(m), style = MaterialTheme.typography.bodyLarge)
                        if (reason != null && !checked) HelperTextInline(reason)
                    }
                }
                missing(m)?.let { need ->
                    Row(Modifier.padding(start = SidePadding, end = SidePadding, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusWord(ok = false, text = needText(need), modifier = Modifier.weight(1f))
                        TextButton(onClick = { onFix(need) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(fixLabel(need))
                        }
                    }
                }
            }
        }
    }
}

/** The button of that state line (spec 3.3): "Set up" for Shizuku, "Open settings" for usage access, else "Allow". */
fun fixLabel(need: Access): String = when (need) {
    Access.SHIZUKU -> "Set up"
    Access.USAGE -> "Open settings"
    else -> "Allow"
}

/** The state line of a value that needs [need] (spec 6.7, Configure). */
fun needText(need: Access): String = when (need) {
    Access.SHIZUKU -> "Needs Shizuku. Shows -- until it connects."
    Access.USAGE -> "Needs usage access"
    Access.ACTIVITY -> "Needs the physical activity permission"
    else -> "Needs ${need.tag}"
}

@Composable
private fun HelperTextInline(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
