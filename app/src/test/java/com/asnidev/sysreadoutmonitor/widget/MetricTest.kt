package com.asnidev.sysreadoutmonitor.widget

import com.asnidev.sysreadoutmonitor.monitor.CoreTicks
import com.asnidev.sysreadoutmonitor.term.Tone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetricTest {

    @Test
    fun idsAreUniqueAndLookedUp() {
        assertEquals(Metric.entries.size, Metric.byId.size)
        assertEquals(listOf(Metric.MEM, Metric.BAT), Metric.of(listOf("mem", "nope", "bat", "mem")))
    }

    @Test
    fun formats() {
        assertEquals("74%", Metric.BAT.format(74.4))
        assertEquals("31.2°C", Metric.BAT_TEMP.format(31.24))
        assertEquals("-312mA", Metric.BAT_MA.format(-312.0))
        assertEquals("1.24W", Metric.BAT_W.format(1.2449))
        assertEquals("1.5M/s", Metric.NET_DOWN.format(1.5 * 1024 * 1024))
        assertEquals("-52dBm", Metric.WIFI.format(-52.0))
        assertEquals("45m", Metric.SCREEN.format(45.0))
        assertEquals("2h05m", Metric.SCREEN.format(125.0))
        assertEquals("1.75", Metric.LOAD1.format(1.75))
        assertEquals("--", Metric.BAT.format(null))
        assertEquals("--", Metric.BAT.format(Double.NaN))
    }

    @Test
    fun tonesComeFromThresholds() {
        assertEquals(Tone.CRIT, Metric.BAT.tone(10.0))
        assertEquals(Tone.WARN, Metric.BAT.tone(20.0))
        assertEquals(Tone.GOOD, Metric.BAT.tone(80.0))
        assertEquals(Tone.WARN, Metric.MEM.tone(75.0))
        assertEquals(Tone.CRIT, Metric.TEMP_MAX.tone(60.0))
        assertEquals(Tone.WARN, Metric.STORAGE.tone(90.0))
        assertEquals(Tone.GOOD, Metric.WIFI.tone(-50.0))
        assertEquals(Tone.CRIT, Metric.CELL.tone(-95.0))
        assertNull(Metric.CLOCK.tone(100.0))
        assertNull(Metric.NET_UP.tone(1e6))
    }

    @Test
    fun gaugeFractions() {
        assertEquals(0.5, Metric.BAT.fraction(50.0), 1e-9)
        assertEquals(1.0, Metric.BAT.fraction(150.0), 1e-9)
        assertEquals(0.0, Metric.WIFI.fraction(-120.0), 1e-9)
        assertEquals(0.5, Metric.WIFI.fraction(-70.0), 1e-9)
        // Network speed on a log scale up to 100 MB/s.
        assertEquals(0.0, Metric.NET_DOWN.fraction(0.0), 1e-9)
        assertEquals(1.0, Metric.NET_DOWN.fraction(100.0 * 1024 * 1024), 1e-9)
        assertEquals(0.5, Metric.NET_DOWN.fraction(Math.sqrt(100.0 * 1024 * 1024)), 1e-9)
        assertEquals(0.0, Metric.BAT.fraction(Double.NaN), 1e-9)
    }

    @Test
    fun usedPercent() {
        assertEquals(25.0, MetricMath.usedPercent(400, 300)!!, 1e-9)
        assertNull(MetricMath.usedPercent(0, 0))
        assertEquals(100.0, MetricMath.usedPercent(100, -5)!!, 1e-9)
    }

    @Test
    fun swapFromMeminfo() {
        val meminfo = "MemTotal:  8000000 kB\nSwapTotal:  4000000 kB\nSwapFree:   3000000 kB\n"
        assertEquals(25.0, MetricMath.swapPercent(meminfo)!!, 1e-9)
        assertNull(MetricMath.swapPercent("SwapTotal:  0 kB\nSwapFree: 0 kB"))
        assertNull(MetricMath.swapPercent("MemTotal: 1 kB"))
    }

    @Test
    fun clockAveragesCoresThatReport() {
        val cur = listOf(1_000_000L, null, 500_000L)
        val max = listOf(2_000_000L, 2_000_000L, 2_000_000L)
        assertEquals(37.5, MetricMath.clockPercent(cur, max)!!, 1e-9)
        // The emulator: no real readings.
        assertNull(MetricMath.clockPercent(listOf(null, null), max))
    }

    @Test
    fun ratesNeedTwoGoodReadings() {
        assertEquals(500.0, MetricMath.rate(1_000, 2_000, 2_000)!!, 1e-9)
        assertNull(MetricMath.rate(2_000, 1_000, 1_000)) // counter reset
        assertNull(MetricMath.rate(-1, 1_000, 1_000)) // no counter
        assertNull(MetricMath.rate(1_000, 2_000, 0))
    }

    @Test
    fun batteryCurrentAndPower() {
        assertEquals(false, MetricMath.isMicroamps(-1_500))
        assertEquals(true, MetricMath.isMicroamps(-450_000))
        assertEquals(-450.0, MetricMath.milliamps(-450_000, true), 1e-9)
        assertEquals(-12.0, MetricMath.milliamps(-12_000, true), 1e-9)
        assertEquals(1.9, MetricMath.watts(3_800, 500.0), 1e-9)
    }

    @Test
    fun cpuLoadOverAllCores() {
        val a = mapOf(0 to CoreTicks(100, 1_000), 1 to CoreTicks(0, 1_000))
        val b = mapOf(0 to CoreTicks(200, 1_100), 1 to CoreTicks(0, 1_100), 2 to CoreTicks(5, 10))
        assertEquals(50.0, MetricMath.cpuLoad(a, b)!!, 1e-9)
        assertNull(MetricMath.cpuLoad(a, a))
    }

    @Test
    fun loadAndTemperature() {
        assertEquals(1.25, MetricMath.loadAverage("1.25 0.80 0.50 2/900 1234\n")!!, 1e-9)
        assertNull(MetricMath.loadAverage(""))
        assertEquals(48.5, MetricMath.maxTemperature(mapOf("cpu" to 48.5f, "bat" to 31f))!!, 1e-4)
        assertNull(MetricMath.maxTemperature(emptyMap()))
    }
}
