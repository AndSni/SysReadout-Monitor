package com.asnidev.sysreadoutmonitor.widget

import com.asnidev.sysreadoutmonitor.ui.settings.Contrast
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetPrefsTest {

    @Test
    fun roundTrip() {
        val p = WidgetPrefs(
            WidgetKind.GRAPH, listOf("mem", "bat"), background = 0x112233, transparency = 40,
            text = 0xABCDEF, accent = 0x1ABC9C, byState = false, windowMin = 360, labels = false,
        )
        val all = mapOf(7 to p, 12 to WidgetPrefs(WidgetKind.DIGITS))
        assertEquals(all, WidgetPrefs.mapFromJson(WidgetPrefs.mapToJson(all)))
    }

    @Test
    fun coloursAreStoredAsHex() {
        val o = WidgetPrefs(WidgetKind.GAUGE, background = 0x0A0B0C).toJson()
        assertEquals("#0A0B0C", o.getString("background"))
    }

    @Test
    fun brokenTextGivesNoWidgets() {
        assertEquals(emptyMap<Int, WidgetPrefs>(), WidgetPrefs.mapFromJson(null))
        assertEquals(emptyMap<Int, WidgetPrefs>(), WidgetPrefs.mapFromJson("{not json"))
        // Bad ids and unknown kinds are skipped; the rest stays.
        val s = """{"x":{"kind":"gauge"},"3":{"kind":"clock"},"4":"text","5":{"kind":"gauge"}}"""
        assertEquals(setOf(5), WidgetPrefs.mapFromJson(s).keys)
    }

    @Test
    fun valuesOutOfRangeAreFixed() {
        val o = JSONObject()
            .put("kind", "digits")
            .put("metrics", org.json.JSONArray(listOf("bat", "nope", "mem", "bat", "swap", "clock", "storage", "wifi", "cell")))
            .put("background", "#12345")
            .put("transparency", 250)
            .put("text", "zzzzzz")
            .put("windowMin", 7)
        val p = WidgetPrefs.fromJson(o, WidgetKind.GAUGE)
        assertEquals(WidgetKind.DIGITS, p.kind)
        // Unknown and repeated ids go; at most 6 stay.
        assertEquals(listOf("bat", "mem", "swap", "clock", "storage", "wifi"), p.metrics)
        assertEquals(WidgetPrefs.BREEZE_BG, p.background)
        assertEquals(100, p.transparency)
        assertEquals(WidgetPrefs.BREEZE_FG, p.text)
        assertEquals(60, p.windowMin)
    }

    @Test
    fun eachKindKeepsItsLimit() {
        val gauge = WidgetPrefs(WidgetKind.GAUGE, listOf("mem", "bat")).normalized()
        assertEquals(listOf("mem"), gauge.metrics)
        val graph = WidgetPrefs(WidgetKind.GRAPH, listOf("mem", "bat", "swap")).normalized()
        assertEquals(listOf("mem", "bat"), graph.metrics)
        val empty = WidgetPrefs(WidgetKind.GRAPH, listOf("nope")).normalized()
        assertEquals(WidgetKind.GRAPH.defaults, empty.metrics)
    }

    @Test
    fun transparencyBecomesAlpha() {
        assertEquals(255, WidgetPrefs.alpha(0))
        assertEquals(0, WidgetPrefs.alpha(100))
        assertEquals(128, WidgetPrefs.alpha(50))
        val p = WidgetPrefs(WidgetKind.DIGITS, background = 0x232627, transparency = 0)
        assertEquals(0xFF232627.toInt(), p.backgroundArgb)
    }

    @Test
    fun hexParsing() {
        assertEquals(0x3DAEE9, WidgetPrefs.parseHex("#3daee9"))
        assertEquals(0x3DAEE9, WidgetPrefs.parseHex(" 3DAEE9 "))
        assertNull(WidgetPrefs.parseHex("#3DAEE"))
        assertNull(WidgetPrefs.parseHex("#3DAEEG"))
        assertNull(WidgetPrefs.parseHex(null))
    }

    @Test
    fun defaultsUseKnownMetrics() {
        WidgetKind.entries.forEach { k ->
            assertTrue(k.defaults.all { it in Metric.byId })
            assertTrue(k.defaults.size <= k.maxMetrics)
        }
    }

    @Test
    fun everyPresetIsReadable() {
        assertEquals(listOf("Breeze dark", "Light", "Black", "High contrast"), WidgetPrefs.PRESETS.map { it.name })
        WidgetPrefs.PRESETS.forEach { p ->
            val text = Contrast.ratio(p.text, p.background)
            val accent = Contrast.ratio(p.accent, p.background)
            assertTrue("${p.name}: text contrast $text", text >= Contrast.TEXT)
            // The accent colours values when "colour by state" is off: text too.
            assertTrue("${p.name}: accent contrast $accent", accent >= Contrast.TEXT)
        }
    }

    @Test
    fun theDefaultIsTheFirstPreset() {
        val d = WidgetPrefs(WidgetKind.DIGITS)
        assertEquals(WidgetPrefs.PRESETS.first(), d.preset)
        val light = WidgetPrefs.PRESETS[1]
        val p = light.applyTo(d.copy(transparency = 50, labels = false))
        assertEquals(light, p.preset)
        // Only the three colours change.
        assertEquals(50, p.transparency)
        assertEquals(false, p.labels)
        assertNull(p.copy(accent = 0x123456).preset)
    }

    @Test
    fun everyPaletteColourHasOneName() {
        assertEquals(WidgetPrefs.PALETTE.toSet(), WidgetPrefs.PALETTE_NAMES.keys)
        assertEquals(WidgetPrefs.PALETTE.size, WidgetPrefs.PALETTE_NAMES.values.toSet().size)
        assertEquals("Breeze red", WidgetPrefs.colourName(0xED1515))
        assertEquals("Custom colour", WidgetPrefs.colourName(0x123456))
    }
}
