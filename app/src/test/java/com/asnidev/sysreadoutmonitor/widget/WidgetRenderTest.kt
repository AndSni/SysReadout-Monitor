package com.asnidev.sysreadoutmonitor.widget

import com.asnidev.sysreadoutmonitor.ui.settings.Contrast
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRenderTest {

    private val nan = Float.NaN

    @Test
    fun smallWidgetsAreDrawnAtFullSize() {
        val s = RenderMath.bitmapSize(110, 110, 2.625f)
        assertEquals(288, s.width)
        assertEquals(288, s.height)
        assertEquals(1f, s.scale)
    }

    @Test
    fun bigWidgetsStayUnderTheBitmapLimit() {
        listOf(1.0f, 2.625f, 3.5f, 4f).forEach { density ->
            val s = RenderMath.bitmapSize(400, 300, density)
            assertTrue("density $density: ${s.width}x${s.height}", s.width * s.height <= RenderMath.MAX_PIXELS)
            // Same shape as the widget.
            assertEquals(4.0 / 3, s.width.toDouble() / s.height, 0.02)
            // Well under the binder's 1 MB.
            assertTrue(s.width * s.height * 4 < 1_000_000)
        }
    }

    @Test
    fun unknownSizeFallsBack() {
        val s = RenderMath.bitmapSize(0, -1, 2f)
        assertEquals(RenderMath.FALLBACK_DP * 2, s.width)
        assertEquals(RenderMath.FALLBACK_DP * 2, s.height)
    }

    @Test
    fun downsamplingAveragesAndKeepsGaps() {
        val v = floatArrayOf(1f, 3f, nan, nan, 5f, nan)
        val d = RenderMath.downsample(v, 3)
        assertEquals(2f, d[0])
        assertTrue(d[1].isNaN())
        assertEquals(5f, d[2])
        // Short input stays as it is.
        assertArrayEquals(v, RenderMath.downsample(v, 10), 0f)
    }

    @Test
    fun segmentsSplitAtGaps() {
        val v = floatArrayOf(1f, 2f, nan, 4f, nan, nan, nan, 8f, 9f, nan)
        val s = RenderMath.segments(v, maxGap = 2).map { it.toList() }
        // One missing point is still joined; three are a gap.
        assertEquals(listOf(listOf(0, 1, 3), listOf(7, 8)), s)
        val strict = RenderMath.segments(v, maxGap = 1).map { it.toList() }
        assertEquals(listOf(listOf(0, 1), listOf(3), listOf(7, 8)), strict)
        assertTrue(RenderMath.segments(floatArrayOf(nan, nan), 1).isEmpty())
    }

    @Test
    fun gapScalesWithDownsampling() {
        assertEquals(2, RenderMath.gapAfter(2, 60, 100))
        assertEquals(1, RenderMath.gapAfter(2, 1440, 150))
        assertEquals(2, RenderMath.gapAfter(15, 180, 20))
    }

    @Test
    fun rangesForGraphs() {
        assertEquals(0.0 to 100.0, RenderMath.range(floatArrayOf(40f, 60f), Metric.MEM))
        val (lo, hi) = RenderMath.range(floatArrayOf(30f, nan, 40f), Metric.BAT_TEMP)
        assertEquals(29.0, lo, 1e-6)
        assertEquals(41.0, hi, 1e-6)
        // Flat lines get some room; positive values don't go below 0.
        val (flo, fhi) = RenderMath.range(floatArrayOf(0.5f, 0.5f), Metric.LOAD1)
        assertEquals(0.0, flo, 1e-6)
        assertTrue(fhi > 0.5)
        assertEquals(Metric.WIFI.min to Metric.WIFI.max, RenderMath.range(floatArrayOf(nan), Metric.WIFI))
    }

    @Test
    fun minMaxIgnoresGaps() {
        assertEquals(2f to 9f, RenderMath.minMax(floatArrayOf(nan, 9f, 2f, nan)))
        assertNull(RenderMath.minMax(floatArrayOf(nan)))
    }

    @Test
    fun minMaxIncludesTheCurrentValue() {
        val v = floatArrayOf(6f, 7f, nan)
        assertEquals(3f to 7f, RenderMath.minMax(v, 3.0))
        assertEquals(6f to 9f, RenderMath.minMax(v, 9.0))
    }

    @Test
    fun minMaxWithOnlyTheCurrentValue() {
        assertEquals(5f to 5f, RenderMath.minMax(FloatArray(0), 5.0))
        assertNull(RenderMath.minMax(FloatArray(0), null))
    }

    @Test
    fun minMaxIgnoresNaNCurrent() {
        assertEquals(2f to 9f, RenderMath.minMax(floatArrayOf(9f, 2f), Double.NaN))
        assertNull(RenderMath.minMax(FloatArray(0), Double.NaN))
    }

    @Test
    fun rangeIncludesTheCurrentValue() {
        val (lo, hi) = RenderMath.range(floatArrayOf(30f, 40f), Metric.BAT_TEMP, 50.0)
        assertTrue("lo $lo", lo < 30.0)
        assertTrue("hi $hi", hi > 50.0)
        val (lo2, hi2) = RenderMath.range(floatArrayOf(30f, 40f), Metric.BAT_TEMP, 20.0)
        assertTrue("lo $lo2", lo2 < 20.0)
        assertTrue("hi $hi2", hi2 > 40.0)
        // Percent metrics keep the fixed range.
        assertEquals(0.0 to 100.0, RenderMath.range(floatArrayOf(40f), Metric.MEM, 99.0))
    }

    @Test
    fun coloursByState() {
        assertEquals(RenderMath.RED, RenderMath.colour(Metric.BAT, 10.0, byState = true, accent = 0x123456))
        assertEquals(0x123456, RenderMath.colour(Metric.BAT, 10.0, byState = false, accent = 0x123456))
        // No state for clocks, and none without a value.
        assertEquals(0x123456, RenderMath.colour(Metric.CLOCK, 99.0, byState = true, accent = 0x123456))
        assertEquals(0x123456, RenderMath.colour(Metric.BAT, null, byState = true, accent = 0x123456))
    }

    @Test
    fun windowLabels() {
        assertEquals(listOf("15m", "1h", "6h", "24h"), WidgetPrefs.WINDOWS.map(RenderMath::windowLabel))
    }

    @Test
    fun stateColoursReadOnEveryBackground() {
        val light = 0xFCFCFC
        val dark = 0x232627
        for ((v, base) in listOf(10.0 to RenderMath.RED, 50.0 to RenderMath.GREEN)) {
            // Battery 10 % is critical (red), 50 % is good (green); memory 75 % warns (orange).
            val m = Metric.BAT
            for (bg in listOf(light, dark, 0x000000, 0xFFFFFF, 0x808080)) {
                val c = RenderMath.colour(m, v, byState = true, accent = 0, background = bg)
                assertTrue("battery $v on ${bg.toString(16)}: ${c.toString(16)}", Contrast.ratio(c, bg) >= 3.0 || Contrast.ratio(c, bg) >= Contrast.ratio(base, bg))
            }
        }
        for (bg in listOf(light, dark, 0x000000, 0xFFFFFF)) {
            val orange = RenderMath.colour(Metric.MEM, 75.0, byState = true, accent = 0, background = bg)
            assertTrue("orange on ${bg.toString(16)}", Contrast.ratio(orange, bg) >= 3.0)
            val green = RenderMath.colour(Metric.BAT, 50.0, byState = true, accent = 0, background = bg)
            assertTrue("green on ${bg.toString(16)}", Contrast.ratio(green, bg) >= 3.0)
        }
        // The Breeze colours stay on the Breeze background and on black.
        assertEquals(RenderMath.YELLOW, RenderMath.colour(Metric.MEM, 75.0, byState = true, accent = 0, background = dark))
        assertEquals(RenderMath.GREEN, RenderMath.colour(Metric.BAT, 50.0, byState = true, accent = 0, background = 0x000000))
        // The darker variant is the same hue family: green stays green-dominant.
        val g = RenderMath.colour(Metric.BAT, 50.0, byState = true, accent = 0, background = light)
        assertTrue(((g shr 8) and 0xFF) > ((g shr 16) and 0xFF) && ((g shr 8) and 0xFF) > (g and 0xFF))
        // The accent is not changed.
        assertEquals(0xFAFAFA, RenderMath.colour(Metric.BAT, 50.0, byState = false, accent = 0xFAFAFA, background = light))
    }
}
