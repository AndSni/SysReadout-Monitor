package com.asnidev.sysreadoutmonitor.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties

/** Side padding of rows and text (spec 2.5). */
val SidePadding = 16.dp

/** Wider windows get one centred column of this width (spec 2.5). */
val MaxContentWidth = 600.dp

/** Above this font scale a segmented row becomes a radio dialog (spec 2.6, 2.9). */
const val SEGMENTS_MAX_FONT_SCALE = 1.3f

/** The smallest touch target (WCAG 2.2, Material). */
private val Target = 48.dp

/**
 * A settings screen: top app bar with Up, a snackbar host, and one scrolling column of at most
 * [MaxContentWidth], centred. Edge to edge: the Scaffold applies the system bar insets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScaffold(
    title: String,
    onUp: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    bottomBar: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        bottomBar = bottomBar,
        topBar = {
            // A long title (Permissions and Shizuku) needs two lines at a large font: grow the bar.
            val large = LocalDensity.current.fontScale > SEGMENTS_MAX_FONT_SCALE
            TopAppBar(
                expandedHeight = if (large) 112.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
                title = { Text(title, maxLines = 2, modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onUp, modifier = Modifier.size(Target)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Navigate up")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = MaxContentWidth).fillMaxWidth().verticalScroll(rememberScrollState()),
                content = content,
            )
        }
    }
}

/** Title and optional supporting text (up to 4 lines, so a large font does not cut it). */
@Composable
private fun RowText(title: String, summary: String?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val alpha = if (enabled) 1f else DISABLED_ALPHA
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
        if (summary != null) {
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                maxLines = 4,
            )
        }
    }
}

/** Disabled controls are exempt from the contrast rule; they stay readable. */
private const val DISABLED_ALPHA = 0.6f

/**
 * A row that opens a screen: leading icon (decorative; the title says it), title, one line of
 * supporting text with the current state, and a chevron. 72 dp with two lines, 56 dp with one,
 * and it grows with the font. The row is one merged button node.
 */
@Composable
fun CategoryRow(
    title: String,
    summary: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    chevron: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (summary != null) 72.dp else 56.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = SidePadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(SidePadding))
        }
        RowText(title, summary, Modifier.weight(1f), enabled)
        if (chevron) {
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/** A row that only shows a fact (version, licence). Not a button. */
@Composable
fun InfoRow(title: String, summary: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = SidePadding, vertical = 12.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) { RowText(title, summary, modifier = Modifier.weight(1f)) }
}

/** A row that opens a web page. The address is underlined, so it reads as a link without colour. */
@Composable
fun LinkRow(title: String, url: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(role = Role.Button, onClickLabel = "Open link", onClick = onClick)
            .padding(horizontal = SidePadding, vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(
            url,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline,
        )
    }
}

/** An on/off setting. The whole row toggles (Role.Switch), so TalkBack reads "title, switch, on". */
@Composable
fun SwitchRow(title: String, summary: String?, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (summary != null) 72.dp else 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = SidePadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, summary, Modifier.weight(1f), enabled)
        Spacer(Modifier.width(SidePadding))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A group title, with heading semantics so TalkBack can jump to it. */
@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = SidePadding, end = SidePadding, top = 24.dp, bottom = 8.dp).semantics { heading() },
    )
}

/** Supporting text under a control, in the same side padding as the rows. */
@Composable
fun HelperText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = SidePadding, vertical = 8.dp),
    )
}

/**
 * A choice of 3 to 4 exclusive values (spec 2.7). Segmented buttons at a normal font. Above
 * [SEGMENTS_MAX_FONT_SCALE] they would not fit, so the row shows the current value and opens a
 * radio dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SegmentedRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    if (LocalDensity.current.fontScale > SEGMENTS_MAX_FONT_SCALE) {
        var open by remember { mutableStateOf(false) }
        CategoryRow(title, label(selected), onClick = { open = true })
        if (open) {
            AlertDialog(
                onDismissRequest = { open = false },
                title = { Text(title) },
                text = {
                    FilterObscuredTouches()
                    Column(Modifier.selectableGroup()) {
                        options.forEach { o ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = Target)
                                    .selectable(selected = o == selected, role = Role.RadioButton, onClick = { onSelect(o); open = false }),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = o == selected, onClick = null)
                                Spacer(Modifier.width(SidePadding))
                                Text(label(o), style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
                properties = DialogProperties(),
            )
        }
    } else {
        SectionHeader(title)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = SidePadding)) {
            options.forEachIndexed { i, o ->
                SegmentedButton(
                    selected = o == selected,
                    onClick = { onSelect(o) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    modifier = Modifier.heightIn(min = Target),
                ) { Text(label(o)) }
            }
        }
    }
}

/**
 * A number range (spec 2.7): title, value text, slider with a spoken value ([valueText] as the
 * state description, so TalkBack says "12 sp" and not "37 percent"). The slider's own touch
 * target is 48 dp. The inactive track is the outline colour: the default (secondaryContainer)
 * has only 2.4:1 on the dark surface; outline has at least 3:1 (ContrastTest).
 */
@Composable
fun SliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
    onChangeFinished: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(end = SidePadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        Box(Modifier.weight(1f)) { SectionHeader(title) }
        Text(valueText, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 8.dp))
    }
    val colors = MaterialTheme.colorScheme
    Slider(
        value = value,
        onValueChange = onChange,
        onValueChangeFinished = onChangeFinished,
        valueRange = range,
        steps = steps,
        colors = SliderDefaults.colors(
            inactiveTrackColor = colors.outline,
            inactiveTickColor = colors.surface,
        ),
        modifier = Modifier.padding(horizontal = SidePadding).heightIn(min = Target).semantics { stateDescription = valueText },
    )
}

/**
 * A state as an icon and a word, never colour alone (spec 2.5, 2.9). The icon is decorative:
 * the word carries the meaning.
 */
@Composable
fun StatusWord(ok: Boolean, text: String, modifier: Modifier = Modifier) {
    val colour = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Filled.Check else Icons.Filled.Warning,
            contentDescription = null,
            tint = if (ok) MaterialTheme.colorScheme.primary else colour,
            modifier = Modifier.size(with(LocalDensity.current) { 18.sp.toDp() }),
        )
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = colour)
    }
}

/**
 * The status card of spec 6.2 ("Switched on, not running. [Start now]"). Phase 4 shows it at the
 * top of the category list; until then nothing calls it.
 */
@Composable
fun StatusCard(text: String, actionLabel: String, onAction: () -> Unit) {
    Row(
        Modifier
            .padding(SidePadding)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
            .padding(start = SidePadding, top = 8.dp, bottom = 8.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Button(onClick = onAction, modifier = Modifier.heightIn(min = Target)) { Text(actionLabel) }
    }
}

/** A group of rows on one raised surface (spec 2.6: "card"). Rows keep their own 56 to 72 dp height. */
@Composable
fun SettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .padding(horizontal = SidePadding, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
        content = content,
    )
}

/**
 * A card with a title that shows or hides its text (spec 2.6 "What this does"). The header is
 * one 56 dp button that says "Expanded" or "Collapsed"; the arrow icon is decorative.
 */
@Composable
fun ExpandCard(title: String, modifier: Modifier = Modifier, startOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(startOpen) }
    SettingsCard(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = { open = !open })
                .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                .padding(horizontal = SidePadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
        }
        if (open) content()
    }
}

/** A screen of a later phase. */
@Composable
fun LaterScreen(route: Route, onUp: () -> Unit) {
    SettingsScaffold(route.title, onUp) {
        Text(
            LATER,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(SidePadding),
        )
    }
}

/** The supporting text of categories that are built in a later phase. */
const val LATER = "Available in a later step"
