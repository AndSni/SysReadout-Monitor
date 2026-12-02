package com.asnidev.sysreadoutmonitor.ui.settings

import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.widget.Metric
import com.asnidev.sysreadoutmonitor.widget.MetricGroup
import com.asnidev.sysreadoutmonitor.widget.MetricGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValuesPickerTest {

    private val three = listOf("bat", "mem", "clock")

    @Test
    fun toggleAddsAndRemovesUpToTheLimit() {
        assertEquals(three + "cpu", ValuesPicker.toggle(three, "cpu", max = 6))
        assertEquals(listOf("bat", "clock"), ValuesPicker.toggle(three, "mem", max = 6))
        // Full: nothing changes, and the reason says why.
        val full = listOf("a", "b", "c", "d", "e", "f")
        assertEquals(full, ValuesPicker.toggle(full, "g", max = 6))
        assertEquals("The maximum of 6 values is reached.", ValuesPicker.disabledReason(full, "g", max = 6))
        assertNull(ValuesPicker.disabledReason(full, "a", max = 6))
        assertEquals(listOf("bat", "mem"), ValuesPicker.toggle(listOf("bat"), "mem", max = 2))
        assertEquals(listOf("bat", "mem"), ValuesPicker.toggle(listOf("bat", "mem"), "cpu", max = 2))
    }

    @Test
    fun atLeastOneStays() {
        // The gauge: one value, a tap on another replaces it, and the last one cannot go.
        assertEquals(listOf("mem"), ValuesPicker.toggle(listOf("bat"), "mem", max = 1))
        assertEquals(listOf("bat"), ValuesPicker.toggle(listOf("bat"), "bat", max = 1))
        assertEquals("At least one value must stay.", ValuesPicker.disabledReason(listOf("bat"), "bat", max = 1))
        assertNull(ValuesPicker.disabledReason(listOf("bat"), "mem", max = 1))
        assertEquals(listOf("bat"), ValuesPicker.toggle(listOf("bat"), "bat", max = 6))
        // With min 0 the list may be empty.
        assertEquals(emptyList<String>(), ValuesPicker.toggle(listOf("bat"), "bat", max = 6, min = 0))
        assertEquals("At least 2 values must stay.", ValuesPicker.disabledReason(listOf("a", "b"), "a", max = 6, min = 2))
    }

    @Test
    fun reorder() {
        assertEquals(listOf("mem", "bat", "clock"), ValuesPicker.moveUp(three, "mem"))
        assertEquals(listOf("bat", "clock", "mem"), ValuesPicker.moveDown(three, "mem"))
        // At the ends, or not chosen: nothing changes.
        assertEquals(three, ValuesPicker.moveUp(three, "bat"))
        assertEquals(three, ValuesPicker.moveDown(three, "clock"))
        assertEquals(three, ValuesPicker.moveUp(three, "cpu"))
        assertEquals("Selected (3 of 6)", ValuesPicker.header(three, 6))
    }

    @Test
    fun everyMetricIsInOneGroup() {
        val grouped = MetricGroups.grouped()
        assertEquals(MetricGroup.entries, grouped.map { it.first })
        assertEquals(Metric.entries.toSet(), grouped.flatMap { it.second }.toSet())
        assertEquals(Metric.entries.size, grouped.sumOf { it.second.size })
        assertTrue(grouped.all { it.second.isNotEmpty() })
        assertEquals(MetricGroup.BATTERY, MetricGroups.group(Metric.BAT_W))
        assertEquals(MetricGroup.CPU, MetricGroups.group(Metric.TEMP_MAX))
        assertEquals(MetricGroup.ACTIVITY, MetricGroups.group(Metric.SCREEN))
        assertEquals("Battery level", MetricGroups.title(Metric.BAT))
    }

    @Test
    fun needsAndMissing() {
        assertNull(MetricGroups.needs(Metric.BAT))
        assertEquals(Access.SHIZUKU, MetricGroups.needs(Metric.CPU))
        assertEquals(Access.USAGE, MetricGroups.needs(Metric.SCREEN))
        assertEquals(Access.ACTIVITY, MetricGroups.needs(Metric.STEPS))
        val rows = AccessItem.entries.map { AccessRow(it, granted = it != AccessItem.USAGE, blockedForever = false) }
        assertEquals(Access.USAGE, missing(Metric.SCREEN, rows, shizukuAllowed = true))
        assertNull(missing(Metric.STEPS, rows, shizukuAllowed = true))
        // Shizuku is missing only once the check said so, never while it is not known.
        assertEquals(Access.SHIZUKU, missing(Metric.CPU, rows, shizukuAllowed = false))
        assertNull(missing(Metric.CPU, rows, shizukuAllowed = null))
        assertNull(missing(Metric.BAT, rows, shizukuAllowed = false))
        assertEquals("Needs Shizuku. Shows -- until it connects.", needText(Access.SHIZUKU))
    }
}
