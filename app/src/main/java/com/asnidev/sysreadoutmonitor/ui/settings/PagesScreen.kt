package com.asnidev.sysreadoutmonitor.ui.settings

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.asnidev.sysreadoutmonitor.page.Page
import com.asnidev.sysreadoutmonitor.page.PageOrder
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Pages (spec 2.6 category 1 > Pages): order and visibility. Each row has a 48 dp drag handle, the
 * name and a switch. The handle is for touch; "Move up" and "Move down" are custom accessibility
 * actions, and "Edit order" shows them as buttons (drag is never the only way).
 */
@Composable
fun PagesScreen(vm: SettingsViewModel, onUp: () -> Unit) {
    val prefs = vm.prefs.collectAsState().value
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var editOrder by remember { mutableStateOf(false) }
    // The row being dragged, its offset from its own place in px, and the height of one row in px.
    var dragging by remember { mutableStateOf<Page?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var rowPx by remember { mutableIntStateOf(0) }

    SettingsScaffold(Route.DISPLAY_PAGES.title, onUp, snackbar) {
        if (prefs == null) return@SettingsScaffold
        Row(
            Modifier.fillMaxWidth().padding(start = SidePadding, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                if (editOrder) "Use the arrows to move a page." else "Drag to move. Switch to hide.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            )
            TextButton(onClick = { editOrder = !editOrder }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (editOrder) "Done" else "Edit order")
            }
        }
        val order = PageOrder.order(prefs)
        val shown = PageOrder.shown(prefs)
        order.forEachIndexed { i, page ->
            val on = page in shown
            val canSwitch = !on || PageOrder.canHide(prefs, page)
            val isDragged = dragging == page
            val rowModifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .onSizeChanged { if (!isDragged || rowPx == 0) rowPx = it.height }
                .zIndex(if (isDragged) 1f else 0f)
                .graphicsLayer { translationY = if (isDragged) dragY else 0f; alpha = if (isDragged) 0.9f else 1f }
            val handle = Modifier
                .size(48.dp)
                .pointerInput(page, order) {
                    detectDragGestures(
                        onDragStart = { dragging = page; dragY = 0f },
                        onDragEnd = {
                            val to = (i + (dragY / rowPx.coerceAtLeast(1)).roundToInt()).coerceIn(0, order.lastIndex)
                            dragging = null
                            dragY = 0f
                            if (to != i) vm.movePageTo(page, to)
                        },
                        onDragCancel = { dragging = null; dragY = 0f },
                        onDrag = { change, amount -> change.consume(); dragY += amount.y },
                    )
                }
            if (editOrder) {
                // Visible buttons. Each is its own node with its own name.
                Row(rowModifier.padding(start = SidePadding), verticalAlignment = Alignment.CenterVertically) {
                    DragHandle(handle)
                    Spacer(Modifier.width(8.dp))
                    PageName(page, on, canSwitch, Modifier.weight(1f))
                    IconButton(onClick = { vm.movePage(page, -1) }, enabled = i > 0, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move ${page.tab} up")
                    }
                    IconButton(onClick = { vm.movePage(page, 1) }, enabled = i < order.lastIndex, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move ${page.tab} down")
                    }
                    Spacer(Modifier.width(8.dp))
                }
            } else {
                val actions = buildList {
                    if (i > 0) add(CustomAccessibilityAction("Move up") { vm.movePage(page, -1); true })
                    if (i < order.lastIndex) add(CustomAccessibilityAction("Move down") { vm.movePage(page, 1); true })
                }
                Row(
                    rowModifier
                        .toggleable(value = on, enabled = canSwitch, role = Role.Switch, onValueChange = { _ ->
                            vm.togglePage(page)
                            if (on) {
                                scope.launch {
                                    snackbar.currentSnackbarData?.dismiss()
                                    val r = snackbar.showSnackbar("Page hidden", actionLabel = "Undo", duration = SnackbarDuration.Short)
                                    if (r == SnackbarResult.ActionPerformed) vm.showPage(page)
                                }
                            }
                        })
                        .semantics { customActions = actions }
                        .padding(start = SidePadding, end = SidePadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DragHandle(handle)
                    Spacer(Modifier.width(8.dp))
                    PageName(page, on, canSwitch, Modifier.weight(1f))
                    Spacer(Modifier.width(SidePadding))
                    Switch(checked = on, onCheckedChange = null, enabled = canSwitch)
                }
            }
        }
    }
}

/** The grip: three lines. Decorative for TalkBack (Move up and Move down are the accessible way). */
@Composable
private fun DragHandle(modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.Menu, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The page name; "Hidden" in words for a page that is off, and the reason for a locked switch. */
@Composable
private fun PageName(page: Page, on: Boolean, canSwitch: Boolean, modifier: Modifier) {
    Column(modifier.padding(vertical = 4.dp)) {
        Text(page.tab, style = MaterialTheme.typography.bodyLarge)
        val note = when {
            !canSwitch -> "At least one page must show."
            !on -> "Hidden"
            else -> null
        }
        if (note != null) {
            Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
