package com.asnidev.sysreadoutmonitor.widget

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** The three widget kinds; [maxMetrics] is how many values each can show. */
enum class WidgetKind(val id: String, val maxMetrics: Int, val defaults: List<String>) {
    DIGITS("digits", 6, listOf("bat", "mem", "clock", "storage")),
    GAUGE("gauge", 1, listOf("bat")),
    GRAPH("graph", 2, listOf("bat"));

    companion object {
        fun byId(id: String?): WidgetKind? = entries.firstOrNull { it.id == id }
    }
}

/** A colour preset of the configure screen: three colours (0xRRGGBB) set together. */
data class Preset(val name: String, val background: Int, val text: Int, val accent: Int) {
    /** [p] with these colours; everything else stays. */
    fun applyTo(p: WidgetPrefs): WidgetPrefs = p.copy(background = background, text = text, accent = accent)

    fun matches(p: WidgetPrefs): Boolean = p.background == background && p.text == text && p.accent == accent
}

/** The settings of one placed widget, stored per appWidgetId. Colours are 0xRRGGBB. */
data class WidgetPrefs(
    val kind: WidgetKind,
    val metrics: List<String> = kind.defaults,
    val background: Int = BREEZE_BG,
    /** 0 = opaque, 100 = fully transparent. */
    val transparency: Int = 20,
    val text: Int = BREEZE_FG,
    val accent: Int = BREEZE_KEY,
    /** Values and lines in green, yellow or red from the thresholds instead of [accent]. */
    val byState: Boolean = true,
    /** Graph window in minutes. */
    val windowMin: Int = 60,
    val labels: Boolean = true,
) {
    /** The preset whose three colours these are; null for a custom mix. */
    val preset: Preset? get() = PRESETS.firstOrNull { it.matches(this) }

    /** The background as ARGB with the transparency applied. */
    val backgroundArgb: Int get() = (alpha(transparency) shl 24) or (background and RGB)

    fun toJson(): JSONObject = JSONObject()
        .put("kind", kind.id)
        .put("metrics", JSONArray(metrics))
        .put("background", hex(background))
        .put("transparency", transparency)
        .put("text", hex(text))
        .put("accent", hex(accent))
        .put("byState", byState)
        .put("windowMin", windowMin)
        .put("labels", labels)

    /** The same settings with every value inside its allowed range (unknown metrics dropped). */
    fun normalized(): WidgetPrefs {
        val known = metrics.filter { it in Metric.byId }.distinct().take(kind.maxMetrics)
        return copy(
            metrics = known.ifEmpty { kind.defaults },
            background = background and RGB,
            transparency = transparency.coerceIn(0, 100),
            text = text and RGB,
            accent = accent and RGB,
            windowMin = windowMin.takeIf { it in WINDOWS } ?: 60,
        )
    }

    companion object {
        const val BREEZE_BG = 0x232627
        const val BREEZE_FG = 0xFCFCFC
        const val BREEZE_KEY = 0x3DAEE9
        private const val RGB = 0xFFFFFF
        /** Graph windows: 15 min, 1 h, 6 h, 24 h. */
        val WINDOWS = listOf(15, 60, 360, 1440)
        val TRANSPARENCIES = listOf(0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100)

        /** The Breeze palette (normal and intense) plus black and white, for the colour choices. */
        val PALETTE = listOf(
            0x232627, 0x31363B, 0x000000, 0xFFFFFF, 0xFCFCFC, 0x7F8C8D, 0x3DAEE9,
            0xED1515, 0xC0392B, 0x11D116, 0x1CDC9A, 0xF67400, 0xFDBC4B,
            0x1D99F3, 0x9B59B6, 0x8E44AD, 0x1ABC9C, 0x16A085,
        )

        /** The spoken and shown name of each [PALETTE] colour (spec 3.4: "Breeze red, #ED1515, selected"). */
        val PALETTE_NAMES: Map<Int, String> = mapOf(
            0x232627 to "Breeze background",
            0x31363B to "Breeze dark grey",
            0x000000 to "Black",
            0xFFFFFF to "White",
            0xFCFCFC to "Breeze white",
            0x7F8C8D to "Breeze grey",
            0x3DAEE9 to "Breeze light blue",
            0xED1515 to "Breeze red",
            0xC0392B to "Breeze dark red",
            0x11D116 to "Breeze green",
            0x1CDC9A to "Breeze mint",
            0xF67400 to "Breeze orange",
            0xFDBC4B to "Breeze yellow",
            0x1D99F3 to "Breeze blue",
            0x9B59B6 to "Breeze purple",
            0x8E44AD to "Breeze dark purple",
            0x1ABC9C to "Breeze teal",
            0x16A085 to "Breeze dark teal",
        )

        /** The name of [rgb]: its palette name, or "Custom colour". */
        fun colourName(rgb: Int): String = PALETTE_NAMES[rgb and RGB] ?: "Custom colour"

        /**
         * The colour presets (spec 3.4), the default first. Each sets background, text and
         * accent together; text and accent have at least 4.5:1 contrast to the background.
         */
        val PRESETS: List<Preset> = listOf(
            Preset("Breeze dark", BREEZE_BG, BREEZE_FG, BREEZE_KEY),
            Preset("Light", 0xFCFCFC, 0x232627, 0x8E44AD),
            Preset("Black", 0x000000, 0xFCFCFC, 0x3DAEE9),
            Preset("High contrast", 0x000000, 0xFFFFFF, 0xFDBC4B),
        )

        fun alpha(transparency: Int): Int = ((100 - transparency.coerceIn(0, 100)) * 255 + 50) / 100

        fun hex(rgb: Int): String = String.format(Locale.US, "#%06X", rgb and RGB)

        /** `#RRGGBB` or `RRGGBB` to 0xRRGGBB; null for anything else. */
        fun parseHex(s: String?): Int? {
            val t = s?.trim()?.removePrefix("#") ?: return null
            if (t.length != 6 || t.any { it.digitToIntOrNull(16) == null }) return null
            return t.toInt(16)
        }

        fun fromJson(o: JSONObject?, fallback: WidgetKind): WidgetPrefs {
            val kind = WidgetKind.byId(o?.optString("kind")) ?: fallback
            val d = WidgetPrefs(kind)
            if (o == null) return d
            val list = o.optJSONArray("metrics")?.let { a -> (0 until a.length()).map { a.optString(it) } }
            return WidgetPrefs(
                kind = kind,
                metrics = list ?: d.metrics,
                background = parseHex(o.optString("background")) ?: d.background,
                transparency = o.optInt("transparency", d.transparency),
                text = parseHex(o.optString("text")) ?: d.text,
                accent = parseHex(o.optString("accent")) ?: d.accent,
                byState = o.optBoolean("byState", d.byState),
                windowMin = o.optInt("windowMin", d.windowMin),
                labels = o.optBoolean("labels", d.labels),
            ).normalized()
        }

        /** Every widget's settings as one JSON object keyed by appWidgetId. */
        fun mapToJson(all: Map<Int, WidgetPrefs>): String = JSONObject().apply {
            all.forEach { (id, p) -> put(id.toString(), p.toJson()) }
        }.toString()

        /** The reverse of [mapToJson]; broken entries are skipped, broken text gives an empty map. */
        fun mapFromJson(s: String?): Map<Int, WidgetPrefs> {
            val o = runCatching { JSONObject(s ?: return emptyMap()) }.getOrElse { return emptyMap() }
            val out = HashMap<Int, WidgetPrefs>()
            o.keys().forEach { key ->
                val id = key.toIntOrNull() ?: return@forEach
                val entry = o.optJSONObject(key) ?: return@forEach
                val kind = WidgetKind.byId(entry.optString("kind")) ?: return@forEach
                out[id] = fromJson(entry, kind)
            }
            return out
        }
    }
}
