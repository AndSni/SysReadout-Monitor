package com.asnidev.sysreadoutmonitor.ui.widgetconfig

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.asnidev.sysreadoutmonitor.ui.settings.Contrast
import com.asnidev.sysreadoutmonitor.widget.Metric
import com.asnidev.sysreadoutmonitor.widget.MetricGroups
import com.asnidev.sysreadoutmonitor.widget.Preset
import com.asnidev.sysreadoutmonitor.widget.WidgetKind
import com.asnidev.sysreadoutmonitor.widget.WidgetPrefs
import kotlin.math.abs

/** The three tabs of the configure screen (spec 3.2). */
enum class ConfigTab(val label: String, val extra: String) {
    VALUES("Values", "values"),
    COLOURS("Colours", "colours"),
    LAYOUT("Layout", "layout");

    companion object {
        /** The debug extra `--es tab values|colours|layout`; anything else is [VALUES]. */
        fun byExtra(s: String?): ConfigTab = entries.firstOrNull { it.extra == s?.trim()?.lowercase() } ?: VALUES
    }
}

/** What "Add widget" or "Save" does next (spec 3.6). */
enum class ConfirmStep {
    /** Save and close with RESULT_OK. */
    SAVE,

    /** Show the consent sheet first; both of its buttons save and close with RESULT_OK. */
    ASK_CONSENT,
}

/** The texts and rules of the configure screen. Pure. */
object WidgetConfigText {
    const val PREVIEW_NOTE = "Preview. The size depends on your launcher."
    const val LOW_CONTRAST = "Low contrast. The text may be hard to read."
    const val BY_STATE = "Colour by state"
    const val BY_STATE_NOTE = "Values show green, orange or red by their level. Off: values use the accent colour."
    const val TRANSPARENCY = "Background transparency"
    const val WINDOW = "Graph window"
    const val WINDOW_NOTE = "A longer window needs the history to be on."
    const val LABELS = "Show labels"
    const val FONT_TITLE = "Font"
    const val FONT_INFO = "Widgets use your phone's font."
    const val PRESET = "Preset"
    const val CUSTOM = "Custom"
    const val HEX_ERROR = "Enter 6 hex digits, for example 3DAEE9"
    const val CANCEL = "Cancel"
    const val SHIZUKU_NOT_RUNNING = "Shizuku is not running."

    // The consent sheet (spec 3.6). The body is the consent screen's text (ConsentText), so the
    // user agrees to the same thing in both places.
    const val CONSENT_TITLE = "Make this widget live?"
    const val CONSENT_ACCEPT = "Accept and switch on"
    const val CONSENT_PLACE_OFF = "Place it switched off"

    /** Below this text/background contrast the hint shows (spec 3.4: 3:1, without transparency). */
    const val LOW_CONTRAST_RATIO = 3.0

    fun title(kind: WidgetKind): String = when (kind) {
        WidgetKind.DIGITS -> "Digits widget"
        WidgetKind.GAUGE -> "Gauge widget"
        WidgetKind.GRAPH -> "Graph widget"
    }

    fun confirm(isNew: Boolean): String = if (isNew) "Add widget" else "Save"

    /** The consent sheet shows only when a new widget is added without the current consent. */
    fun confirmStep(isNew: Boolean, consentCurrent: Boolean): ConfirmStep =
        if (isNew && !consentCurrent) ConfirmStep.ASK_CONSENT else ConfirmStep.SAVE

    fun lowContrast(p: WidgetPrefs): Boolean = Contrast.ratio(p.text, p.background) < LOW_CONTRAST_RATIO

    /** "20 %". */
    fun transparency(t: Int): String = "$t %"

    /** "15 min", "1 h", "6 h", "24 h". */
    fun window(min: Int): String = if (min < 60) "$min min" else "${min / 60} h"

    /** "Battery level shows -- on this phone." */
    fun noData(m: Metric): String = "${MetricGroups.title(m)} shows -- on this phone."

    /**
     * The values that show `--` in the preview. Only after [MIN_SAMPLES] samples: some values
     * (CPU load, network speed) need two readings before they have one.
     */
    fun noDataNotes(chosen: List<Metric>, values: Map<Metric, Double?>, samples: Int): List<String> =
        if (samples < MIN_SAMPLES) emptyList() else chosen.filter { values[it] == null }.map(::noData)

    /** The preview for TalkBack: "Digits widget preview: Battery level 100%, Memory used 49%". */
    fun previewDescription(kind: WidgetKind, chosen: List<Metric>, values: Map<Metric, Double?>): String =
        "${title(kind)} preview: " + chosen.joinToString(", ") { "${MetricGroups.title(it)} ${it.format(values[it])}" }

    /** "Breeze red, #ED1515, selected" (spec 3.4). */
    fun swatch(rgb: Int, selected: Boolean): String =
        WidgetPrefs.colourName(rgb) + ", " + WidgetPrefs.hex(rgb) + if (selected) ", selected" else ""

    const val MIN_SAMPLES = 2
}

/**
 * The state of one configure screen: the settings being edited, the tab and the open sheets.
 * The activity owns it; the screen reads it and calls the functions. Main thread only.
 */
class WidgetConfigState(val id: Int, val kind: WidgetKind, val isNew: Boolean, start: WidgetPrefs, tab: ConfigTab) {

    /** The settings on screen; saved only on "Add widget" or "Save". */
    var prefs by mutableStateOf(start.normalized())
        private set

    var tab by mutableStateOf(tab)

    /** The consent sheet of spec 3.6 is open. */
    var consentSheet by mutableStateOf(false)

    /** The Shizuku setup sheet ("Set up" on a value that needs Shizuku) is open. */
    var shizukuSheet by mutableStateOf(false)

    val title: String get() = WidgetConfigText.title(kind)
    val confirmLabel: String get() = WidgetConfigText.confirm(isNew)
    val chosen: List<Metric> get() = Metric.of(prefs.metrics)
    val lowContrast: Boolean get() = WidgetConfigText.lowContrast(prefs)

    /** Any change; the result is kept inside the allowed ranges. */
    fun update(transform: (WidgetPrefs) -> WidgetPrefs) {
        prefs = transform(prefs).copy(kind = kind).normalized()
    }

    fun setMetrics(ids: List<String>) = update { it.copy(metrics = ids) }

    fun applyPreset(p: Preset) = update(p::applyTo)

    fun setBackground(rgb: Int) = update { it.copy(background = rgb) }

    fun setText(rgb: Int) = update { it.copy(text = rgb) }

    fun setAccent(rgb: Int) = update { it.copy(accent = rgb) }

    fun setTransparency(t: Int) = update { it.copy(transparency = WidgetPrefs.TRANSPARENCIES.minBy { s -> abs(s - t) }) }

    fun setWindow(min: Int) = update { it.copy(windowMin = min) }

    fun setLabels(on: Boolean) = update { it.copy(labels = on) }

    fun setByState(on: Boolean) = update { it.copy(byState = on) }
}
