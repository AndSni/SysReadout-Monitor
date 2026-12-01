package com.asnidev.sysreadoutmonitor.page

import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.ReadoutLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfTest {

    private val d = MonitorPrefs()

    @Test
    fun intervalCyclesThroughTheChoices() {
        var p = d.copy(intervalSec = 1)
        val seen = (1..4).map { p = Conf.apply(p, ConfAction.Interval); p.intervalSec }
        assertEquals(listOf(2, 5, 10, 1), seen)
    }

    @Test
    fun pagesHideAndShowButConfStays() {
        val hidden = Conf.apply(d, ConfAction.TogglePage(Page.APPS))
        assertEquals(setOf("apps"), hidden.hidden)
        assertFalse(Page.APPS in Page.arrange(hidden.order, hidden.hidden))
        assertEquals(d.hidden, Conf.apply(hidden, ConfAction.TogglePage(Page.APPS)).hidden)
        assertEquals(d, Conf.apply(d, ConfAction.TogglePage(Page.CONF)))
    }

    @Test
    fun movingAPageKeepsHiddenOnesInPlace() {
        val p = Conf.apply(d.copy(hidden = setOf("mem")), ConfAction.MovePage(Page.POWER, -1))
        assertEquals(listOf("sys", "cpu", "power", "mem", "net", "scan", "apps", "sensors", "storage", "journal", "shell"), p.order)
        assertEquals(listOf(Page.SYS, Page.CPU, Page.POWER, Page.NET), Page.arrange(p.order, p.hidden).take(4))
        // Already first: nothing to do.
        assertEquals(d, Conf.apply(d, ConfAction.MovePage(Page.SYS, -1)))
    }

    @Test
    fun togglesFlipTheirSetting() {
        Setting.entries.forEach { s ->
            val flipped = Conf.apply(d, ConfAction.Toggle(s))
            assertEquals(s.name, !s.get(d), s.get(flipped))
            assertEquals(s.name, d, Conf.apply(flipped, ConfAction.Toggle(s)))
        }
    }

    @Test
    fun opensOnSysUnlessAskedToRemember() {
        assertFalse(d.rememberPage)
        assertTrue(Conf.apply(d, ConfAction.Toggle(Setting.REMEMBER_PAGE)).rememberPage)
        assertTrue(d.banner)
    }

    @Test
    fun textSizeResets() {
        assertEquals(MonitorPrefs.DEFAULT_SP, Conf.apply(d.copy(textSp = 18f), ConfAction.TextSize).textSp)
        assertTrue(Conf.apply(d, ConfAction.License("hack")) == d)
    }

    @Test
    fun widgetSwitchesAreTheViewModels() {
        // The switch itself is the view model's (disclaimer, service); the settings don't change here.
        assertEquals(d, Conf.apply(d, ConfAction.Widgets))
        assertEquals(d, Conf.apply(d, ConfAction.WidgetWakeLock))
        assertTrue(Conf.apply(d, ConfAction.WakeLockOn).widgetWakeLock)
    }

    @Test
    fun lockScreenIsHiddenByDefaultAndToggles() {
        assertEquals(ReadoutLock.HIDE, d.readoutLock)
        val system = Conf.apply(d, ConfAction.WidgetLockScreen)
        assertEquals(ReadoutLock.NO_VALUES, system.readoutLock)
        assertEquals(d, Conf.apply(system, ConfAction.WidgetLockScreen))
        // "show" has no line on conf; a tap there hides it.
        assertEquals(ReadoutLock.HIDE, Conf.apply(d.copy(readoutLock = ReadoutLock.SHOW), ConfAction.WidgetLockScreen).readoutLock)
    }

    @Test
    fun widgetIntervalCycles() {
        var p = d
        val seen = (1..4).map { p = Conf.apply(p, ConfAction.WidgetInterval); p.widgetIntervalSec }
        assertEquals(listOf(5, 10, 30, 2), seen)
    }

    @Test
    fun notifyMetricsToggleUpToTheLimit() {
        assertEquals(listOf("bat", "mem", "clock"), d.notifyMetrics)
        assertEquals(listOf("bat", "clock"), Conf.apply(d, ConfAction.NotifyMetric("mem")).notifyMetrics)
        val full = d.copy(notifyMetrics = listOf("a", "b", "c", "d", "e", "f"))
        assertEquals(full, Conf.apply(full, ConfAction.NotifyMetric("g")))
    }
}
