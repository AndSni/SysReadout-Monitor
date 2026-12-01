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
