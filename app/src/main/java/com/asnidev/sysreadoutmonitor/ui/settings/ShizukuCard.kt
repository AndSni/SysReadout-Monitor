package com.asnidev.sysreadoutmonitor.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.asnidev.sysreadoutmonitor.monitor.ShizukuState

/**
 * The Shizuku setup of spec 2.8: a status line and four steps, each Done, Next or Locked as an
 * icon and a word, with the one button that does the next step. Stateless: the access screen,
 * `access/shizuku` and (phase 5) the configure screen's bottom sheet give it the state.
 * Plain look; the ui-ux-designer styles it.
 *
 * @param state null while not known yet: the card shows "Checking…" and no steps, never a guess.
 * @param accessMissing usage or notification access is not granted (step 4).
 * @param onAction a button; [ShizukuAction.INSTALL] and [ShizukuAction.UPDATE] open the download page.
 */
@Composable
fun ShizukuCard(
    state: ShizukuState?,
    isSui: Boolean,
    accessMissing: Boolean,
    onAction: (ShizukuAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val steps = state?.let { ShizukuSteps.steps(it, accessMissing) }.orEmpty()
    val action = state?.let { ShizukuSteps.action(it, accessMissing) }
    val actionStep = action?.let(ShizukuSteps::actionStep)
    Column(modifier.fillMaxWidth()) {
        Text(
            "Shizuku (optional)",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = SidePadding, vertical = 8.dp).semantics { heading() },
        )
        HelperText(ShizukuSteps.ABOUT)
        Row(
            Modifier.padding(horizontal = SidePadding, vertical = 4.dp).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Status: ", style = MaterialTheme.typography.bodyLarge)
            if (state == null) {
                Text(ShizukuSteps.CHECKING, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                StatusWord(ok = ShizukuSteps.connected(state), text = ShizukuSteps.statusWord(state, isSui))
            }
        }
        if (action == ShizukuAction.RESTART_HELPER) {
            FilledTonalButton(onClick = { onAction(action) }, modifier = Modifier.padding(horizontal = SidePadding).heightIn(min = 48.dp)) {
                Text(action.label)
            }
        }
        // The steps sit on one raised surface, so they read as one stepper. None while checking.
        if (steps.isNotEmpty()) Column(
            Modifier
                .padding(horizontal = SidePadding, vertical = 8.dp)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
                .padding(vertical = 4.dp),
        ) {
            steps.forEachIndexed { i, s ->
                StepRow(
                    number = i + 1,
                    step = s,
                    button = action?.takeIf { actionStep == s.step && s.status == StepStatus.NEXT },
                    onAction = onAction,
                )
            }
        }
        if (actionStep == ShizukuStep.ACCESS) HelperText(ShizukuSteps.ACCESS_NOTE)
        var howTo by rememberSaveable { mutableStateOf(false) }
        TextButton(
            onClick = { howTo = !howTo },
            modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp).semantics { stateDescription = if (howTo) "Expanded" else "Collapsed" },
        ) {
            Text("How to start it")
        }
        if (howTo) HelperText(ShizukuSteps.HOW_TO_START)
        HelperText(ShizukuSteps.AFTER_RESTART)
    }
}

@Composable
private fun StepRow(number: Int, step: StepState, button: ShizukuAction?, onAction: (ShizukuAction) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = SidePadding, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when (step.status) {
                StepStatus.DONE -> Icons.Filled.CheckCircle
                StepStatus.NEXT -> Icons.AutoMirrored.Filled.ArrowForward
                StepStatus.LOCKED -> Icons.Filled.Lock
            },
            contentDescription = null, // the word says it
            tint = if (step.status == StepStatus.LOCKED) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text("$number. ${step.step.title}", style = MaterialTheme.typography.bodyLarge)
            Text(step.status.word, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (button != null) {
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = { onAction(button) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(button.label) }
        }
    }
}
