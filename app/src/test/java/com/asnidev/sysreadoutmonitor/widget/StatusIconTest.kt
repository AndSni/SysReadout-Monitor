package com.asnidev.sysreadoutmonitor.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusIconTest {

    @Test
    fun iconText() {
        val m = Metric.MEM
        assertEquals("0", StatusIcon.iconText(m, 0.0))
        assertEquals("8", StatusIcon.iconText(m, 8.0))
        assertEquals("37", StatusIcon.iconText(m, 37.2))
        assertEquals("99", StatusIcon.iconText(m, 99.0))
        assertEquals("100", StatusIcon.iconText(m, 99.6))
        assertEquals("100", StatusIcon.iconText(m, 100.0))
        assertEquals("-5", StatusIcon.iconText(Metric.BAT_TEMP, -5.4))
        assertEquals("--", StatusIcon.iconText(m, null))
        assertEquals("--", StatusIcon.iconText(m, Double.NaN))
        // Never more than 3 characters.
        assertEquals("999", StatusIcon.iconText(Metric.TEMP_MAX, 1234.0))
        assertEquals("-99", StatusIcon.iconText(Metric.BAT_TEMP, -150.0))
    }

    @Test
    fun onlyEligibleValues() {
        val eligible = setOf(Metric.BAT, Metric.BAT_TEMP, Metric.MEM, Metric.SWAP, Metric.CLOCK, Metric.STORAGE, Metric.CPU, Metric.TEMP_MAX)
        assertEquals(eligible, StatusIcon.ELIGIBLE)
        Metric.entries.filter { it !in eligible }.forEach { m ->
            assertNull(m.id, StatusIcon.iconText(m, 5.0))
            assertEquals(StatusIcon.NO_FIT, StatusIcon.reason(m))
        }
        eligible.forEach { assertNull(StatusIcon.reason(it)) }
    }

    @Test
    fun invertedOnlyAtCriticalAndWhenSwitchedOn() {
        assertTrue(StatusIcon.inverted(Metric.MEM, 95.0, invertCritical = true))
        assertFalse(StatusIcon.inverted(Metric.MEM, 95.0, invertCritical = false))
        assertFalse(StatusIcon.inverted(Metric.MEM, 75.0, invertCritical = true)) // warning, not critical
        assertTrue(StatusIcon.inverted(Metric.BAT, 10.0, invertCritical = true))
        assertTrue(StatusIcon.inverted(Metric.TEMP_MAX, 60.0, invertCritical = true))
        assertFalse(StatusIcon.inverted(Metric.MEM, null, invertCritical = true))
        assertFalse(StatusIcon.inverted(Metric.MEM, Double.NaN, invertCritical = true))
        // A value with no good or bad never inverts.
        assertFalse(StatusIcon.inverted(Metric.CLOCK, 100.0, invertCritical = true))
    }

    /** A monospace font: each character is 0.55 of the text size wide. */
    private val mono: (String, Float) -> Float = { s, size -> s.length * 0.55f * size }

    @Test
    fun layoutFits() {
        listOf("8", "37", "--", "-5", "100", "-99").forEach { t ->
            val spec = IconLayout.fit(t, mono)
            val width = mono(t, spec.textSizePx) * spec.scaleX
            assertTrue("$t is $width wide", width <= IconLayout.SIZE)
            val height = spec.textSizePx * IconLayout.DIGIT_HEIGHT
            assertTrue("$t is $height high", height <= IconLayout.SIZE)
            assertTrue(spec.baselinePx in height..IconLayout.SIZE.toFloat())
        }
        // 2 digits: about 64 px high; 3 digits: about 56 px and squeezed.
        assertEquals(64f, IconLayout.fit("37", mono).textSizePx * IconLayout.DIGIT_HEIGHT, 0.5f)
        val three = IconLayout.fit("100", mono)
        assertEquals(56f, three.textSizePx * IconLayout.DIGIT_HEIGHT, 0.5f)
        assertTrue(three.scaleX < 1f)
        assertEquals(1f, IconLayout.fit("8", mono).scaleX, 0f)
    }

    @Test
    fun postsOnlyOnChangeAndNotTooOften() {
        // First post, and a changed setup (another value, lock mode): at once.
        assertTrue(StatusGate.due(null, "mem|HIDE", null, "37|false", 0, 0, 2000))
        assertTrue(StatusGate.due("mem|HIDE", "cpu|HIDE", "37|false", "37|false", 1000, 1100, 2000))
        // Same icon: never, however long ago.
        assertFalse(StatusGate.due("mem|HIDE", "mem|HIDE", "37|false", "37|false", 0, 600_000, 2000))
        // Changed icon: only after the interval.
        assertFalse(StatusGate.due("mem|HIDE", "mem|HIDE", "37|false", "38|false", 1000, 2500, 2000))
        assertTrue(StatusGate.due("mem|HIDE", "mem|HIDE", "37|false", "38|false", 1000, 3000, 2000))
        assertTrue(StatusGate.due("mem|HIDE", "mem|HIDE", "95|false", "95|true", 1000, 3000, 2000))
    }
}
