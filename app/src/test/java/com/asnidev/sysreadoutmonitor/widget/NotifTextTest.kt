package com.asnidev.sysreadoutmonitor.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotifTextTest {

    private val values = mapOf(
        Metric.BAT to 74.0, Metric.MEM to 61.0, Metric.CPU to 37.0,
        Metric.STORAGE to 23.0, Metric.CLOCK to null, Metric.SWAP to 5.0,
    )

    private fun lines(n: Int) = NotifText.readout(listOf(Metric.BAT, Metric.MEM, Metric.CPU, Metric.STORAGE, Metric.CLOCK, Metric.SWAP).take(n), values)

    @Test
    fun oneValue() {
        val l = lines(1)
        assertEquals("bat 74%", l.title)
        assertNull(l.text)
        assertEquals(listOf("Battery level  74%"), l.bigLines)
    }

    @Test
    fun threeValuesStayOnTheTitle() {
        val l = lines(3)
        assertEquals("bat 74% · mem 61% · cpu 37%", l.title)
        assertNull(l.text)
        assertEquals(3, l.bigLines.size)
    }

    @Test
    fun fourAndSixValues() {
        val four = lines(4)
        assertEquals("bat 74% · mem 61% · cpu 37%", four.title)
        assertEquals("storage 23%", four.text)
        val six = lines(6)
        assertEquals("storage 23% · clock -- · swap 5%", six.text)
        assertEquals(6, six.bigLines.size)
        assertEquals("CPU clock speed (% of maximum)  --", six.bigLines[4])
    }

    @Test
    fun emptyAndStatusTitle() {
        assertEquals(NotifText.EMPTY, NotifText.readout(emptyList(), emptyMap()).title)
        assertEquals("Memory used 61%", NotifText.statusTitle(Metric.MEM, 61.0))
        assertEquals("CPU load not available", NotifText.statusTitle(Metric.CPU, null))
        assertEquals("Updated live · every 2 s", NotifText.statusText(2))
    }
}
