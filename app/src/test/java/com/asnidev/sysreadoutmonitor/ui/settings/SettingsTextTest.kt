package com.asnidev.sysreadoutmonitor.ui.settings

import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.ReadoutLock
import com.asnidev.sysreadoutmonitor.widget.WidgetKind
import com.asnidev.sysreadoutmonitor.widget.WidgetPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTextTest {

    private val d = MonitorPrefs()
    private val installedAt = 1_796_127_603_028L
    private val acceptedMs = 1_800_000_000_123L

    private fun lines(text: String) = text.lines().filter { it.isNotBlank() }

    /** `key = value` of [section] (`[name]` up to the next section). */
    private fun section(text: String, name: String): Map<String, String> {
        val all = text.lines()
        val start = all.indexOf("[$name]")
        assertTrue("no [$name]", start >= 0)
        return all.drop(start + 1).takeWhile { it.isNotBlank() && !it.startsWith("[") }
            .associate { it.substringBefore("=").trim() to it.substringAfter("= ") }
    }

    @Test
    fun defaultsGiveStableKeys() {
        val text = SettingsText.confText(d, emptyMap(), "0.2.0")
        assertEquals("# srm.conf · SR Monitor 0.2.0", lines(text).first())
        assertEquals(
            mapOf(
                "refresh" to "2s", "text_size" to "12sp", "banner" to "on", "remember_page" to "off",
                "pages" to "sys, cpu, mem, power, net, scan, apps, sensors, storage, journal, shell", "hidden" to "none",
            ),
            section(text, "display"),
        )
        assertEquals(mapOf("dns_monitor" to "off", "reverse_dns" to "on"), section(text, "dns"))
        assertEquals(
            listOf(
                "system", "app_switches", "services", "screen_lock", "processes", "connections", "dns",
                "notifications", "notif_titles", "logcat", "logcat_warnings",
            ),
            section(text, "journal").keys.toList(),
        )
        assertEquals(
            mapOf("consent" to "not given", "widgets" to "off", "interval" to "2s", "wake_lock" to "off"),
            section(text, "background"),
        )
        assertEquals(
            mapOf(
                "status_value" to "off", "status_metric" to "mem", "status_invert_critical" to "on",
                "status_lock_screen" to "hide", "readout" to "off", "readout_values" to "bat, mem, clock",
                "readout_lock_screen" to "hide",
            ),
            section(text, "notifications"),
        )
        assertEquals(mapOf("placed" to "none"), section(text, "widgets"))
        // The same settings always give the same text.
        assertEquals(text, SettingsText.confText(d, emptyMap(), "0.2.0"))
    }

    @Test
    fun noInternalOrPrivateValues() {
        val p = d.copy(
            lastPage = "journal", backgroundAccepted = true, consentVersion = 1, consentAt = installedAt,
            consentAcceptedMs = acceptedMs, widgetMapAt = installedAt, dismissedNotice = "status",
        )
        val text = SettingsText.confText(p, emptyMap(), "0.2.0 (debug)")
        assertFalse(text.contains(installedAt.toString()))
        assertFalse(text.contains(acceptedMs.toString()))
        assertFalse(text.contains("lastPage") || text.contains("last_page"))
        assertFalse(text.contains("dismissed"))
        assertFalse(text.contains("widgetMapAt") || text.contains("map_at"))
        assertEquals("accepted (version 1)", section(text, "background")["consent"])
        assertTrue(lines(text).first().endsWith("0.2.0 (debug)"))
    }

    @Test
    fun changedValuesShow() {
        val p = d.copy(
            intervalSec = 5, textSp = 14.5f, banner = false, order = listOf("net", "sys"), hidden = setOf("apps", "scan"),
            dnsVpn = true, evLogcat = false, widgetsEnabled = true, widgetIntervalSec = 30, widgetWakeLock = true,
            readoutOn = true, notifyMetrics = listOf("cpu"), readoutLock = ReadoutLock.NO_VALUES,
            backgroundAccepted = true, consentVersion = 0,
        )
        val text = SettingsText.confText(p, emptyMap(), "0.2.0")
        val display = section(text, "display")
        assertEquals("5s", display["refresh"])
        assertEquals("14.5sp", display["text_size"])
        assertEquals("off", display["banner"])
        assertTrue(display.getValue("pages").startsWith("net, sys, cpu"))
        assertEquals("scan, apps", display["hidden"])
        assertEquals("on", section(text, "dns")["dns_monitor"])
        assertEquals("off", section(text, "journal")["logcat"])
        val bg = section(text, "background")
        assertEquals("accepted (old version 0)", bg["consent"])
        assertEquals("on", bg["widgets"])
        assertEquals("30s", bg["interval"])
        assertEquals("on", bg["wake_lock"])
        val n = section(text, "notifications")
        assertEquals("on", n["readout"])
        assertEquals("cpu", n["readout_values"])
        assertEquals("phone_setting", n["readout_lock_screen"])
    }

    @Test
    fun widgetLinesInIdOrder() {
        val widgets = mapOf(
            42 to WidgetPrefs(WidgetKind.GRAPH, metrics = listOf("cpu", "mem"), transparency = 30, background = 0x000000, byState = false, windowMin = 15),
            7 to WidgetPrefs(WidgetKind.GAUGE),
        )
        val text = SettingsText.confText(d, widgets, "0.2.0")
        assertFalse(text.contains("[widgets]"))
        assertTrue(text.indexOf("[widget 7]") < text.indexOf("[widget 42]"))
        assertEquals(
            mapOf(
                "kind" to "graph", "values" to "cpu, mem", "background" to "#000000", "transparency" to "30%",
                "text" to "#FCFCFC", "accent" to "#3DAEE9", "colour_by_state" to "off", "window" to "15 min", "labels" to "on",
            ),
            section(text, "widget 42"),
        )
        assertEquals("gauge", section(text, "widget 7")["kind"])
        assertEquals("bat", section(text, "widget 7")["values"])
    }
}
