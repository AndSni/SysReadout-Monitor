package com.asnidev.sysreadoutmonitor.ui.widgetconfig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.monitor.ShizukuState
import com.asnidev.sysreadoutmonitor.ui.settings.ConsentText
import com.asnidev.sysreadoutmonitor.ui.settings.Contrast
import com.asnidev.sysreadoutmonitor.ui.settings.FilterObscuredTouches
import com.asnidev.sysreadoutmonitor.ui.settings.HelperText
import com.asnidev.sysreadoutmonitor.ui.settings.InfoRow
import com.asnidev.sysreadoutmonitor.ui.settings.MaxContentWidth
import com.asnidev.sysreadoutmonitor.ui.settings.SEGMENTS_MAX_FONT_SCALE
import com.asnidev.sysreadoutmonitor.ui.settings.SegmentedRow
import com.asnidev.sysreadoutmonitor.ui.settings.SettingsCard
import com.asnidev.sysreadoutmonitor.ui.settings.ShizukuAction
import com.asnidev.sysreadoutmonitor.ui.settings.ShizukuCard
import com.asnidev.sysreadoutmonitor.ui.settings.SidePadding
import com.asnidev.sysreadoutmonitor.ui.settings.SliderRow
import com.asnidev.sysreadoutmonitor.ui.settings.StatusWord
import com.asnidev.sysreadoutmonitor.ui.settings.SwitchRow
import com.asnidev.sysreadoutmonitor.ui.settings.ValuesPickerList
import com.asnidev.sysreadoutmonitor.ui.settings.rememberTouchGuard
import kotlin.math.roundToInt
import com.asnidev.sysreadoutmonitor.widget.Background
import com.asnidev.sysreadoutmonitor.widget.Metric
import com.asnidev.sysreadoutmonitor.widget.SizeDp
import com.asnidev.sysreadoutmonitor.widget.WidgetKind
import com.asnidev.sysreadoutmonitor.widget.WidgetPrefs

/** The Shizuku setup sheet's input: the same card as in settings (spec 2.8). */
class ShizukuSheetState(
    val state: ShizukuState?,
    val isSui: Boolean,
    val accessMissing: Boolean,
    val onAction: (ShizukuAction) -> Unit,
)

/**
 * The configure screen (spec 3.1 to 3.6, mockup 6.5). Works; plain look. The ui-ux-designer
 * styles it; the logic is in [WidgetConfigState], [PreviewData] and the activity.
 *
 * @param frame the newest preview; null while loading.
 * @param previewSize the widget's size in dp (launcher's or [WidgetPreviewSize.default]).
 * @param consentReady the settings are loaded, so "Add widget" knows whether to ask for consent.
 * @param intervalSec the background interval, for the consent text.
 * @param missing what a value needs that is not there now; null when nothing is missing.
 * @param onFix the button of a value's state line; Shizuku opens the sheet ([WidgetConfigState.shizukuSheet]).
 * @param onConfirm "Add widget" or "Save": the activity decides between saving and the consent sheet.
 * @param onAccept the consent sheet's "Accept and switch on".
 * @param onPlaceOff the consent sheet's "Place it switched off".
 * @param onCancel the close button (back does the same, through the activity).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetConfigScreen(
    state: WidgetConfigState,
    frame: PreviewFrame?,
    previewSize: SizeDp,
    consentReady: Boolean,
    intervalSec: Int,
    missing: (Metric) -> Access?,
    onFix: (Access) -> Unit,
    shizuku: ShizukuSheetState,
    onConfirm: () -> Unit,
    onAccept: () -> Unit,
    onPlaceOff: () -> Unit,
    onCancel: () -> Unit,
) {
    val large = LocalDensity.current.fontScale > SEGMENTS_MAX_FONT_SCALE
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.title, maxLines = 2, modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = WidgetConfigText.CANCEL)
                    }
                },
                actions = {
                    Button(onClick = onConfirm, enabled = consentReady, modifier = Modifier.padding(end = 8.dp).heightIn(min = 48.dp)) {
                        Text(state.confirmLabel)
                    }
                },
            )
        },
        bottomBar = {
            // At a large font the top bar button can be cut: it is also here (spec 3.2).
            if (large) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = SidePadding, vertical = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Button(onClick = onConfirm, enabled = consentReady, modifier = Modifier.heightIn(min = 48.dp)) { Text(state.confirmLabel) }
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.fillMaxSize()) {
                PreviewBlock(state, frame, previewSize, notes = !large)
                TabRow(selectedTabIndex = state.tab.ordinal) {
                    ConfigTab.entries.forEach { t ->
                        Tab(selected = state.tab == t, onClick = { state.tab = t }, text = { Text(t.label) })
                    }
                }
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(Modifier.widthIn(max = MaxContentWidth).fillMaxWidth().padding(bottom = 24.dp)) {
                        // At a large font the notes would fill the pinned block: they scroll with the tab instead.
                        if (large) PreviewNotes(state, frame)
                        when (state.tab) {
                            ConfigTab.VALUES -> ValuesPickerList(
                                selected = state.prefs.metrics,
                                max = state.kind.maxMetrics,
                                onChange = state::setMetrics,
                                missing = missing,
                                onFix = onFix,
                            )
                            ConfigTab.COLOURS -> ColoursTab(state)
                            ConfigTab.LAYOUT -> LayoutTab(state)
                        }
                    }
                }
            }
        }
    }
    if (state.consentSheet) ConsentSheet(intervalSec, onAccept, onPlaceOff, onDismiss = { state.consentSheet = false })
    if (state.shizukuSheet) {
        ModalBottomSheet(onDismissRequest = { state.shizukuSheet = false }) {
            FilterObscuredTouches()
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                if (shizuku.state == ShizukuState.NOT_RUNNING) {
                    // The words of spec 6.7; the card below has the "Open Shizuku" button in step 2.
                    StatusWord(
                        ok = false,
                        text = WidgetConfigText.SHIZUKU_NOT_RUNNING,
                        modifier = Modifier.padding(horizontal = SidePadding, vertical = 8.dp),
                    )
                }
                ShizukuCard(shizuku.state, shizuku.isSui, shizuku.accessMissing, shizuku.onAction)
            }
        }
    }
}

/** The pinned preview and its notes (spec 3.2): at most 30 % of a short window. */
@Composable
private fun PreviewBlock(state: WidgetConfigState, frame: PreviewFrame?, size: SizeDp, notes: Boolean) {
    val screenHeight = LocalConfiguration.current.screenHeightDp
    val maxHeight = if (screenHeight < SHORT_WINDOW_DP) (screenHeight * 0.3f).dp else (size.height + 32).dp
    val chosen = state.chosen
    val values = frame?.values.orEmpty()
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(top = 12.dp, bottom = 4.dp)) {
        WidgetPreview(
            frame = frame,
            size = size,
            description = WidgetConfigText.previewDescription(state.kind, chosen, values),
            modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight).padding(horizontal = SidePadding),
        )
        if (notes) PreviewNotes(state, frame)
        if (state.lowContrast) {
            StatusWord(ok = false, text = WidgetConfigText.LOW_CONTRAST, modifier = Modifier.padding(horizontal = SidePadding, vertical = 4.dp))
        }
    }
}

/** "Preview. The size depends on your launcher." and the values that show `--`. */
@Composable
private fun PreviewNotes(state: WidgetConfigState, frame: PreviewFrame?) {
    HelperText(WidgetConfigText.PREVIEW_NOTE)
    WidgetConfigText.noDataNotes(state.chosen, frame?.values.orEmpty(), frame?.samples ?: 0).forEach { HelperText(it) }
}

private const val SHORT_WINDOW_DP = 600

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColoursTab(state: WidgetConfigState) {
    val p = state.prefs
    var editing by remember { mutableStateOf<ColourSlot?>(null) }
    Text(
        WidgetConfigText.PRESET,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(start = SidePadding, top = 16.dp, bottom = 8.dp).semantics { heading() },
    )
    FlowRow(Modifier.padding(horizontal = SidePadding), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WidgetPrefs.PRESETS.forEach { preset ->
            FilterChip(
                selected = p.preset == preset,
                onClick = { state.applyPreset(preset) },
                label = { Text(preset.name) },
                // A check mark as well as the fill: the selection is not colour alone.
                leadingIcon = if (p.preset == preset) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else null,
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
    SettingsCard(Modifier.padding(top = 8.dp)) {
        ColourSlot.entries.forEach { slot -> ColourRow(slot.title, slot.of(p)) { editing = slot } }
    }
    SettingsCard {
        SwitchRow(WidgetConfigText.BY_STATE, WidgetConfigText.BY_STATE_NOTE, p.byState, state::setByState)
    }
    editing?.let { slot ->
        ColourSheet(
            title = slot.title,
            current = slot.of(p),
            onPick = { rgb ->
                slot.set(state, rgb)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

/** The three colours of a widget. */
private enum class ColourSlot(val title: String) {
    BACKGROUND("Background"),
    TEXT("Text"),
    ACCENT("Accent");

    fun of(p: WidgetPrefs): Int = when (this) {
        BACKGROUND -> p.background
        TEXT -> p.text
        ACCENT -> p.accent
    }

    fun set(state: WidgetConfigState, rgb: Int) = when (this) {
        BACKGROUND -> state.setBackground(rgb)
        TEXT -> state.setText(rgb)
        ACCENT -> state.setAccent(rgb)
    }
}

@Composable
private fun ColourRow(title: String, rgb: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClickLabel = "Change $title colour", onClick = onClick)
            .padding(horizontal = SidePadding, vertical = 8.dp)
            // "Background, Breeze background, #232627, button"
            .semantics(mergeDescendants = true) { contentDescription = "$title, ${WidgetPrefs.colourName(rgb)}, ${WidgetPrefs.hex(rgb)}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Swatch(rgb, selected = false, size = 32)
        Spacer(Modifier.width(12.dp))
        Text(WidgetPrefs.hex(rgb), style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Monospace)
    }
}

/**
 * A colour square with an outline. The selected one has a thick outline and a check mark in
 * black or white, whichever reads on the colour (not colour alone, spec 3.4).
 */
@Composable
private fun Swatch(rgb: Int, selected: Boolean, size: Int, modifier: Modifier = Modifier) {
    val outline = MaterialTheme.colorScheme.onSurface
    val mark = if (Contrast.ratio(rgb, 0x000000) >= Contrast.ratio(rgb, 0xFFFFFF)) Color.Black else Color.White
    Box(
        modifier
            .size(size.dp)
            .border(if (selected) 3.dp else 1.dp, outline, RoundedCornerShape(8.dp))
            .padding(if (selected) 4.dp else 1.dp)
            .background(Color(0xFF000000 or rgb.toLong()), RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = mark, modifier = Modifier.size(24.dp))
    }
}

/** The palette (48 dp swatches, named) and "Custom" with a hex field (spec 3.4). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ColourSheet(title: String, current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    var custom by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        FilterObscuredTouches()
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = SidePadding, vertical = 8.dp).semantics { heading() })
            FlowRow(Modifier.padding(horizontal = SidePadding), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WidgetPrefs.PALETTE.forEach { rgb ->
                    val selected = rgb == current
                    Swatch(
                        rgb,
                        selected,
                        size = 48,
                        modifier = Modifier
                            .clickable(role = Role.RadioButton, onClick = { onPick(rgb) })
                            .clearAndSetSemantics { contentDescription = WidgetConfigText.swatch(rgb, selected) },
                    )
                }
            }
            OutlinedButton(onClick = { custom = true }, modifier = Modifier.padding(SidePadding).heightIn(min = 48.dp)) {
                Text(WidgetConfigText.CUSTOM)
            }
        }
    }
    if (custom) CustomColourDialog(current, onPick = { custom = false; onPick(it) }, onDismiss = { custom = false })
}

/**
 * "Custom" (spec 3.4): a hex field and three RGB sliders that stay in step, and a swatch of the
 * result. The OK button needs 6 valid hex digits; the error text says how to fix it.
 */
@Composable
private fun CustomColourDialog(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(WidgetPrefs.hex(current).removePrefix("#")) }
    val parsed = WidgetPrefs.parseHex(text)
    val rgb = parsed ?: current
    fun setChannel(shift: Int, v: Float) {
        val next = (rgb and (0xFF shl shift).inv()) or (v.roundToInt().coerceIn(0, 255) shl shift)
        text = WidgetPrefs.hex(next).removePrefix("#")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(WidgetConfigText.CUSTOM) },
        text = {
            FilterObscuredTouches()
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.removePrefix("#").take(6).uppercase() },
                        singleLine = true,
                        label = { Text("Hex") },
                        prefix = { Text("#") },
                        isError = parsed == null,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Swatch(rgb, selected = false, size = 48)
                }
                if (parsed == null) {
                    Text(
                        WidgetConfigText.HEX_ERROR,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                ChannelSlider("Red", (rgb shr 16) and 0xFF) { setChannel(16, it) }
                ChannelSlider("Green", (rgb shr 8) and 0xFF) { setChannel(8, it) }
                ChannelSlider("Blue", rgb and 0xFF) { setChannel(0, it) }
            }
        },
        confirmButton = {
            TextButton(onClick = { parsed?.let(onPick) }, enabled = parsed != null, modifier = Modifier.heightIn(min = 48.dp)) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(WidgetConfigText.CANCEL) } },
    )
}

/** One RGB channel, 0 to 255. The spoken value is the number ("Red, 61"). The track is the outline colour (3:1). */
@Composable
private fun ChannelSlider(name: String, value: Int, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(56.dp))
        Slider(
            value = value.toFloat(),
            onValueChange = onChange,
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.outline),
            modifier = Modifier.weight(1f).semantics { stateDescription = "$name, $value" },
        )
        Text(value.toString(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(36.dp), textAlign = TextAlign.End)
    }
}

@Composable
private fun LayoutTab(state: WidgetConfigState) {
    val p = state.prefs
    var t by remember(p.transparency) { mutableFloatStateOf(p.transparency.toFloat()) }
    SliderRow(
        WidgetConfigText.TRANSPARENCY,
        WidgetConfigText.transparency(Math.round(t / 10f) * 10),
        t,
        0f..100f,
        steps = WidgetPrefs.TRANSPARENCIES.size - 2,
        onChange = { t = it },
        onChangeFinished = { state.setTransparency(Math.round(t)) },
    )
    if (state.kind == WidgetKind.GRAPH) {
        SegmentedRow(WidgetConfigText.WINDOW, WidgetPrefs.WINDOWS, p.windowMin, WidgetConfigText::window, state::setWindow)
        HelperText(WidgetConfigText.WINDOW_NOTE)
    }
    SettingsCard(Modifier.padding(top = 8.dp)) {
        SwitchRow(WidgetConfigText.LABELS, null, p.labels, state::setLabels)
        InfoRow(WidgetConfigText.FONT_TITLE, WidgetConfigText.FONT_INFO)
    }
}

/**
 * Spec 3.6: one extra step when a new widget is added without the background consent. The
 * body is the consent screen's text ([ConsentText], [Background.BATTERY_COST]): this sheet is
 * an explicit consent UI for the same consent. Dismissing it (back, swipe) changes nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConsentSheet(intervalSec: Int, onAccept: () -> Unit, onPlaceOff: () -> Unit, onDismiss: () -> Unit) {
    val touch = rememberTouchGuard()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        FilterObscuredTouches()
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(
                WidgetConfigText.CONSENT_TITLE,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = SidePadding, vertical = 8.dp).semantics { heading() },
            )
            Text(ConsentText.INTRO, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = SidePadding, vertical = 4.dp))
            ConsentText.points(intervalSec).forEach { point ->
                // A bullet with a hanging indent; the dot is decorative.
                Row(Modifier.padding(horizontal = SidePadding, vertical = 3.dp)) {
                    Text("•", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(24.dp).clearAndSetSemantics {})
                    Text(point, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                }
            }
            SettingsCard(Modifier.padding(top = 12.dp)) {
                Text(Background.BATTERY_COST, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(SidePadding))
            }
            ConsentText.block(Feature.WIDGETS)?.let { block ->
                SettingsCard { Text(block, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(SidePadding)) }
            }
            Text(
                ConsentText.OFF_AT_ANY_TIME,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = SidePadding, vertical = 12.dp),
            )
            // Full-width buttons one above the other: two side by side do not fit at a large font.
            // A consent tap that came through another app's window does nothing (L9).
            Button(
                onClick = touch.guard(onAccept),
                modifier = Modifier.padding(horizontal = SidePadding).fillMaxWidth().heightIn(min = 48.dp).then(touch.modifier),
            ) {
                Text(WidgetConfigText.CONSENT_ACCEPT)
            }
            TextButton(onClick = onPlaceOff, modifier = Modifier.padding(horizontal = SidePadding).fillMaxWidth().heightIn(min = 48.dp)) {
                Text(WidgetConfigText.CONSENT_PLACE_OFF)
            }
        }
    }
}
