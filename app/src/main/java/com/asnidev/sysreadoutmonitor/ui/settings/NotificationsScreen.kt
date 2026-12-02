package com.asnidev.sysreadoutmonitor.ui.settings

import android.os.Build
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import com.asnidev.sysreadoutmonitor.term.Tone
import com.asnidev.sysreadoutmonitor.widget.StatusIconRenderer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.ReadoutLock
import com.asnidev.sysreadoutmonitor.data.StatusLock
import com.asnidev.sysreadoutmonitor.data.SwitchResult
import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.ui.Grants
import com.asnidev.sysreadoutmonitor.widget.Metric
import com.asnidev.sysreadoutmonitor.widget.MetricGroups
import com.asnidev.sysreadoutmonitor.widget.ChannelState
import com.asnidev.sysreadoutmonitor.widget.Channels
import com.asnidev.sysreadoutmonitor.widget.StatusIcon

/** The texts of the readout card (spec 4.5). Pure. */
object ReadoutText {
    const val SWITCH = "Permanent readout"
    const val SWITCH_SUMMARY = "Show chosen values in a notification."
    const val LOCK_NOTE = "Android's own setting for sensitive notifications can hide more."
    const val BLOCKED = "Notifications are blocked"

    fun lock(l: ReadoutLock): String = when (l) {
        ReadoutLock.HIDE -> "Hide"
        ReadoutLock.NO_VALUES -> "Phone setting decides"
        ReadoutLock.SHOW -> "Show values"
    }

    /**
     * The supporting line of a lock-screen choice. "Phone setting decides" is VISIBILITY_PRIVATE
     * with a public version: the values do show when the phone shows all notification content.
     */
    fun lockNote(l: ReadoutLock): String? = when (l) {
        ReadoutLock.NO_VALUES -> "Values show unless your phone hides sensitive notification content."
        else -> null
    }

    /** "Battery level, Memory used, CPU load". */
    fun values(ids: List<String>): String =
        Metric.of(ids).joinToString(", ") { MetricGroups.title(it) }.ifEmpty { "None" }
}

/** The texts of the status-bar value card (spec 4.5). Pure. */
object StatusText {
    const val SWITCH = "Status-bar value"
    const val SWITCH_SUMMARY = "Show one live number in the status bar."
    const val INVERT = "Invert when critical"
    const val INVERT_SUMMARY = "At the critical level the number shows cut out of a filled square."
    const val LOCK_NOTE = "The number is in the icon. Hide keeps it off the lock screen."
    const val NEEDS_SHIZUKU = "Needs Shizuku"

    fun lock(l: StatusLock): String = when (l) {
        StatusLock.HIDE -> "Hide"
        StatusLock.SHOW -> "Show the number"
    }

    const val NO_FIT_HEADING = "Not available here"
    const val PREVIEW = "Preview"
    const val PREVIEW_NOTE = "The icon as Android draws it: at actual size and 3 times larger."
    const val LEGEND = "First pair: a normal level. Second pair: the critical level, inverted."
    const val NO_CRITICAL = "This value has no critical level, so the inverted style never shows."
    const val DARK_BAR = "Dark bar"
    const val LIGHT_BAR = "Light bar"

    /** The number the preview shows for a normal level. */
    const val SAMPLE = 37.0

    /** A value at the critical level of [m] for the inverted preview; null when [m] has none (for example the clock). */
    fun criticalSample(m: Metric): Double? = listOf(5.0, 10.0, 60.0, 95.0, 99.0).firstOrNull { m.tone(it) == Tone.CRIT }

    /** The preview as one sentence for TalkBack. */
    fun previewDescription(normal: String, critical: String?): String =
        "Preview: the number $normal on a dark and a light status bar, at actual size and 3 times larger." +
            (critical?.let { " At the critical level: $it, cut out of a filled square." } ?: "")

    /** "Value: Memory used". */
    fun value(id: String): String = "Value: " + (Metric.byId[id]?.let(MetricGroups::title) ?: id)

    /** The channel's state line (spec 4.2); null when there is nothing to say (OK, or the app line already says it). */
    fun channel(s: ChannelState): String? = when (s) {
        ChannelState.HIDDEN -> "Hidden in Android settings"
        ChannelState.OK, ChannelState.APP_BLOCKED, ChannelState.MISSING -> null
    }
}

/** The texts of the help card "If the icon does not show" (spec 4.5). Pure. Checks 1, 2 and 6 have a live state. */
object IconHelpText {
    const val TITLE = "If the icon does not show"
    const val INTRO = "Do these checks in this order."
    const val OK = "OK"
    const val BLOCKED = "Blocked. Allow notifications for SR Monitor."
    const val HIDDEN = "Hidden. Set the importance to Low or higher."
    const val RESTRICTED = "Restricted. Android may stop the service."

    /** The six checks of spec 4.5, in order. */
    val CHECKS = listOf(
        "Notifications are on for SR Monitor (Android 13 and newer).",
        "The channel \"Status-bar value\" is not set to None or Min in Android settings.",
        "Pixel phones: in Android settings, Notifications, switch on \"Show silent notifications in the status bar\". The name can differ.",
        "Samsung phones: in Android settings, Notifications, Status bar, choose \"Show notification icons: All\".",
        "The status bar has room. When it is full, Android folds the extra icons into a dot.",
        "Battery use for SR Monitor is \"Unrestricted\".",
    )
}

/**
 * Notifications (spec 4.5, 6.4): the status-bar value card and the permanent readout card.
 * Works; plain look.
 */
@Composable
fun NotificationsScreen(vm: SettingsViewModel, onOpen: (Route) -> Unit, onConsent: (Feature) -> Unit, onUp: () -> Unit) {
    val context = LocalContext.current
    val grants = LocalGrants.current
    val prefs = vm.prefs.collectAsState().value
    val resumes by vm.resumes.collectAsState()
    val enabled = remember(resumes) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    // The channels exist from here on, so "Android notification settings" opens them even before the service ran.
    val channels = remember(resumes) {
        Channels.ensure(context)
        Channels.state(context, Channels.STATUS) to Channels.state(context, Channels.READOUT)
    }
    val rows = remember(resumes) { grants.rows() }
    val shizukuAllowed = rememberShizukuAllowed(resumes)
    val unrestricted = remember(resumes) { unrestricted(context) }
    SettingsScaffold(Route.NOTIFICATIONS.title, onUp) {
        if (prefs == null) return@SettingsScaffold
        if (!enabled) {
            Row(Modifier.padding(horizontal = SidePadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusWord(ok = false, text = ReadoutText.BLOCKED, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { allowNotifications(grants) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Allow") }
            }
        }
        StatusValueCard(
            prefs = prefs,
            channel = channels.first,
            missing = { m -> missing(m, rows, shizukuAllowed) },
            onSwitch = { v -> switchFeature(vm, grants, Feature.STATUS, v, onConsent) },
            onUpdate = vm::update,
            onSetUpShizuku = { onOpen(Route.ACCESS_SHIZUKU) },
            onChannelSettings = { grants.channelSettings(Channels.STATUS) },
        )
        SettingsCard(Modifier.padding(top = 8.dp)) {
            val on = prefs.readoutOn && prefs.backgroundAccepted
            SwitchRow(ReadoutText.SWITCH, ReadoutText.SWITCH_SUMMARY, on, onChange = { v -> switchFeature(vm, grants, Feature.READOUT, v, onConsent) })
            CategoryRow("Values", ReadoutText.values(prefs.notifyMetrics), onClick = { onOpen(Route.NOTIFICATIONS_READOUT_VALUES) })
            Text(
                "Lock screen",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = SidePadding, end = SidePadding, top = 16.dp, bottom = 4.dp).semantics { heading() },
            )
            Column(Modifier.selectableGroup()) {
                ReadoutLock.entries.forEach { l ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(prefs.readoutLock == l, role = Role.RadioButton) { vm.update { it.copy(readoutLock = l) } }
                            .padding(horizontal = SidePadding),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = prefs.readoutLock == l, onClick = null)
                        Column(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp)) {
                            Text(ReadoutText.lock(l), style = MaterialTheme.typography.bodyLarge)
                            ReadoutText.lockNote(l)?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            HelperText(ReadoutText.LOCK_NOTE)
            ChannelLine(channels.second) { grants.channelSettings(Channels.READOUT) }
            CategoryRow("Android notification settings", null, onClick = { grants.channelSettings(Channels.READOUT) })
        }
        // Last, collapsed: the checks for a missing icon (spec 6.4).
        IconHelpCard(
            channel = channels.first,
            unrestricted = unrestricted,
            onAppSettings = { grants.appNotificationSettings() },
            onChannelSettings = { grants.channelSettings(Channels.STATUS) },
            onBattery = { grants.open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
        )
    }
}

/**
 * The status-bar value card (spec 4.5): switch, value (one of [StatusIcon.ELIGIBLE]; the others
 * disabled with the reason), invert when critical, lock screen, and the channel. Plain look; the
 * ui-ux-designer adds the icon preview ([com.asnidev.sysreadoutmonitor.widget.StatusIconRenderer]) and the help card.
 */
@Composable
fun StatusValueCard(
    prefs: MonitorPrefs,
    channel: ChannelState,
    missing: (Metric) -> Access?,
    onSwitch: (Boolean) -> Unit,
    onUpdate: ((MonitorPrefs) -> MonitorPrefs) -> Unit,
    onSetUpShizuku: () -> Unit,
    onChannelSettings: () -> Unit,
) {
    SettingsCard(Modifier.padding(top = 8.dp)) {
        SwitchRow(StatusText.SWITCH, StatusText.SWITCH_SUMMARY, prefs.statusOn && prefs.backgroundAccepted, onChange = onSwitch)
        ChannelLine(channel, onChannelSettings)
    }
    ExpandCard(StatusText.value(prefs.statusMetric)) {
        Column(Modifier.selectableGroup()) {
            val (fit, noFit) = Metric.entries.partition { StatusIcon.eligible(it) }
            fit.forEach { m -> ValueChoice(m, prefs.statusMetric == m.id, missing(m), onSetUpShizuku) { onUpdate { it.copy(statusMetric = m.id) } } }
            // The reason is the same for all of them: say it once, not on every row.
            Text(
                StatusText.NO_FIT_HEADING,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = SidePadding, end = SidePadding, top = 16.dp).semantics { heading() },
            )
            Text(
                StatusIcon.NO_FIT,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = SidePadding, vertical = 4.dp),
            )
            noFit.forEach { m -> ValueChoice(m, selected = false, need = null, onSetUp = {}, onSelect = {}) }
        }
    }
    StatusIconPreview(prefs)
    SettingsCard {
        SwitchRow(StatusText.INVERT, StatusText.INVERT_SUMMARY, prefs.statusInvertCritical, onChange = { v -> onUpdate { it.copy(statusInvertCritical = v) } })
        Text(
            "Lock screen",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = SidePadding, end = SidePadding, top = 16.dp, bottom = 4.dp).semantics { heading() },
        )
        Column(Modifier.selectableGroup()) {
            StatusLock.entries.forEach { l ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(prefs.statusLock == l, role = Role.RadioButton) { onUpdate { it.copy(statusLock = l) } }
                        .padding(horizontal = SidePadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = prefs.statusLock == l, onClick = null)
                    Text(StatusText.lock(l), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
        HelperText(StatusText.LOCK_NOTE)
        CategoryRow("Android notification settings", null, onClick = onChannelSettings)
    }
}

/**
 * One radio row of the value list. A value that does not fit the icon is disabled and its reason
 * is spoken as the row state (the visible reason stands once above these rows). A value that needs
 * Shizuku stays selectable and shows the need with the "Set up" button (spec 6.7).
 */
@Composable
private fun ValueChoice(m: Metric, selected: Boolean, need: Access?, onSetUp: () -> Unit, onSelect: () -> Unit) {
    val reason = StatusIcon.reason(m)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected, enabled = reason == null, role = Role.RadioButton, onClick = onSelect)
            .semantics { if (reason != null) stateDescription = reason }
            .padding(horizontal = SidePadding, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = reason == null)
        Text(MetricGroups.title(m), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(start = 12.dp))
    }
    if (reason == null && need == Access.SHIZUKU) {
        Row(Modifier.padding(start = SidePadding, end = SidePadding, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusWord(ok = false, text = StatusText.NEEDS_SHIZUKU, modifier = Modifier.weight(1f))
            TextButton(onClick = onSetUp, modifier = Modifier.heightIn(min = 48.dp)) { Text(fixLabel(Access.SHIZUKU)) }
        }
    }
}

/**
 * The icon preview (spec 4.5, 6.4): the real bitmap from [StatusIconRenderer] on a dark and a
 * light mock status bar, at actual size (24 dp) and 3 times larger. The bars use fixed Breeze
 * colours, as a real status bar does not follow this screen's theme. Android keeps only the
 * alpha of the icon and tints it, so the light bar tints it dark. With "Invert when critical"
 * on, the critical style shows too. The bars carry a text caption, so the dark and the light
 * bar are not told apart by colour alone. The whole preview is one node for TalkBack.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusIconPreview(prefs: MonitorPrefs) {
    val metric = Metric.byId[prefs.statusMetric] ?: Metric.MEM
    val normal = StatusIcon.iconText(metric, StatusText.SAMPLE) ?: return
    val criticalValue = if (prefs.statusInvertCritical) StatusText.criticalSample(metric) else null
    val critical = criticalValue?.let { StatusIcon.iconText(metric, it) }
    SettingsCard(Modifier.padding(top = 8.dp)) {
        Column(
            Modifier
                .padding(SidePadding)
                .semantics(mergeDescendants = true) { contentDescription = StatusText.previewDescription(normal, critical) },
        ) {
            Text(StatusText.PREVIEW, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(8.dp))
            MockBar(StatusText.DARK_BAR, barColour = BAR_DARK, iconColour = BAR_DARK_ICON, normal, critical, border = false)
            Spacer(Modifier.height(8.dp))
            MockBar(StatusText.LIGHT_BAR, barColour = BAR_LIGHT, iconColour = BAR_LIGHT_ICON, normal, critical, border = true)
            Text(
                StatusText.PREVIEW_NOTE,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (critical != null) {
                Text(StatusText.LEGEND, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (prefs.statusInvertCritical && criticalValue == null) {
                Text(StatusText.NO_CRITICAL, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// Breeze: the dark status bar is the terminal background with white icons; the light one is the
// Breeze white with dark icons. Both pairs are well over 4.5:1.
private val BAR_DARK = Color(0xFF232627)
private val BAR_DARK_ICON = Color(0xFFFCFCFC)
private val BAR_LIGHT = Color(0xFFFCFCFC)
private val BAR_LIGHT_ICON = Color(0xFF232627)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MockBar(caption: String, barColour: Color, iconColour: Color, normal: String, critical: String?, border: Boolean) {
    val shape = RoundedCornerShape(8.dp)
    FlowRow(
        Modifier
            .fillMaxWidth()
            .background(barColour, shape)
            .then(if (border) Modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // The caption sits in a box as tall as the large icon, so it centres on the icons.
        Box(Modifier.height(72.dp).widthIn(min = 72.dp), contentAlignment = Alignment.CenterStart) {
            Text(caption, style = MaterialTheme.typography.labelLarge, color = iconColour)
        }
        IconPair(normal, inverted = false, iconColour)
        if (critical != null) IconPair(critical, inverted = true, iconColour)
    }
}

/** One icon at actual size (24 dp, what the status bar draws) and at 3 times that (72 dp). Decorative. */
@Composable
private fun IconPair(text: String, inverted: Boolean, tint: Color) {
    val bitmap = remember(text, inverted) { StatusIconRenderer().draw(text, inverted).asImageBitmap() }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(bitmap, contentDescription = null, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(24.dp))
        Image(bitmap, contentDescription = null, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(72.dp))
    }
}

/**
 * "If the icon does not show" (spec 4.5): six checks, collapsed by default. The app can read
 * checks 1, 2 and 6, so each of them shows its live state as an icon and a word, with a button
 * to the Android screen that fixes it. The other three are text.
 */
@Composable
fun IconHelpCard(
    channel: ChannelState,
    unrestricted: Boolean,
    onAppSettings: () -> Unit,
    onChannelSettings: () -> Unit,
    onBattery: () -> Unit,
) {
    ExpandCard(IconHelpText.TITLE, Modifier.padding(top = 8.dp)) {
        Text(
            IconHelpText.INTRO,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = SidePadding),
        )
        IconHelpText.CHECKS.forEachIndexed { i, text ->
            val state: Pair<Boolean, String>? = when (i) {
                0 -> (channel != ChannelState.APP_BLOCKED) to (if (channel == ChannelState.APP_BLOCKED) IconHelpText.BLOCKED else IconHelpText.OK)
                1 -> (channel != ChannelState.HIDDEN) to (if (channel == ChannelState.HIDDEN) IconHelpText.HIDDEN else IconHelpText.OK)
                5 -> unrestricted to (if (unrestricted) IconHelpText.OK else IconHelpText.RESTRICTED)
                else -> null
            }
            val fix: (() -> Unit)? = when (i) {
                0 -> onAppSettings
                1 -> onChannelSettings
                5 -> onBattery
                else -> null
            }
            // The number and the text read as one node; the state line and its button follow.
            Row(Modifier.padding(start = SidePadding, end = SidePadding, top = 12.dp)) {
                Text("${i + 1}.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(28.dp))
                Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            }
            if (state != null) {
                Row(
                    Modifier.padding(start = SidePadding + 28.dp, end = SidePadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusWord(ok = state.first, text = state.second, modifier = Modifier.weight(1f))
                }
                if (!state.first && fix != null) {
                    TextButton(onClick = fix, modifier = Modifier.padding(start = SidePadding + 20.dp).heightIn(min = 48.dp)) {
                        Text("Open Android settings")
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** "Hidden in Android settings" with the button to Android's channel settings; nothing when the channel is fine. */
@Composable
fun ChannelLine(state: ChannelState, onOpen: () -> Unit) {
    val text = StatusText.channel(state) ?: return
    Row(Modifier.padding(horizontal = SidePadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusWord(ok = false, text = text, modifier = Modifier.weight(1f))
        TextButton(onClick = onOpen, modifier = Modifier.heightIn(min = 48.dp)) { Text("Open Android notification settings") }
    }
}

/**
 * A background feature's switch on a settings screen: without the consent, the consent screen;
 * on with it, and a notification feature on Android 13 and newer, the notification permission.
 */
fun switchFeature(vm: SettingsViewModel, grants: Grants, f: Feature, on: Boolean, onConsent: (Feature) -> Unit) {
    when (vm.setFeature(f, on)) {
        is SwitchResult.NeedsConsent -> onConsent(f)
        is SwitchResult.Applied -> if (on && vm.needsNotificationPermission(f)) {
            vm.waitForNotifications(f)
            grants.askNotificationPermission()
        }
    }
}

/** "Allow" on the blocked line: the dialog on Android 13 and newer, else the app's notification settings. */
private fun allowNotifications(grants: Grants) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) grants.grant(AccessItem.POST_NOTIFICATIONS) else grants.appNotificationSettings()
}

/** `notifications/readout/values`: the readout's values picker (up to [MonitorPrefs.MAX_NOTIFY]). */
@Composable
fun ReadoutValuesScreen(vm: SettingsViewModel, onOpen: (Route) -> Unit, onUp: () -> Unit) {
    val grants = LocalGrants.current
    val prefs = vm.prefs.collectAsState().value
    val resumes by vm.resumes.collectAsState()
    val rows = remember(resumes) { grants.rows() }
    val shizukuAllowed = rememberShizukuAllowed(resumes)
    SettingsScaffold(Route.NOTIFICATIONS_READOUT_VALUES.title, onUp) {
        if (prefs == null) return@SettingsScaffold
        ValuesPickerList(
            selected = Metric.of(prefs.notifyMetrics).map { it.id },
            max = MonitorPrefs.MAX_NOTIFY,
            onChange = { ids -> vm.update { it.copy(notifyMetrics = ids) } },
            missing = { m -> missing(m, rows, shizukuAllowed) },
            onFix = { need -> if (need == Access.SHIZUKU) onOpen(Route.ACCESS_SHIZUKU) else grants.grant(need) },
        )
    }
}

/** What [m] needs and does not have now; Shizuku counts as missing only once the check said so. */
fun missing(m: Metric, rows: List<AccessRow>, shizukuAllowed: Boolean?): Access? {
    val need = MetricGroups.needs(m) ?: return null
    return when (need) {
        Access.SHIZUKU -> need.takeIf { shizukuAllowed == false }
        else -> need.takeIf { rows.firstOrNull { r -> r.item.access == need }?.granted == false }
    }
}
