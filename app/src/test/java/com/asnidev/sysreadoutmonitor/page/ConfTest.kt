package com.asnidev.sysreadoutmonitor.page

import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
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
    fun widgetsAreOffUntilAccepted() {
        assertFalse(d.widgetsOn)
        assertFalse(d.copy(widgetsEnabled = true).widgetsOn)
        assertTrue(d.copy(widgetsEnabled = true, widgetsAccepted = true).widgetsOn)
        // The switch itself is the view model's (disclaimer, service); the settings don't change here.
        assertEquals(d, Conf.apply(d, ConfAction.Widgets))
        assertEquals(d, Conf.apply(d, ConfAction.WidgetWakeLock))
        assertTrue(Conf.apply(d, ConfAction.WakeLockOn).widgetWakeLock)
    }

    @Test
    fun lockScreenIsHiddenByDefaultAndToggles() {
        assertTrue(d.widgetLockHide)
        val system = Conf.apply(d, ConfAction.WidgetLockScreen)
        assertFalse(system.widgetLockHide)
        assertEquals(d, Conf.apply(system, ConfAction.WidgetLockScreen))
        assertEquals(system, MonitorPrefs.fromJson(system.toJson()))
        assertTrue(MonitorPrefs.fromJson("{\"intervalSec\":2}").widgetLockHide)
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

    @Test
    fun widgetSettingsAreSaved() {
        val p = d.copy(
            widgetsEnabled = true, widgetsAccepted = true, widgetIntervalSec = 10, widgetWakeLock = true,
            notifyMetrics = listOf("cpu"), widgetsConsentAt = 1_700_000_000_000, widgetMapAt = 1_700_000_000_000,
        )
        assertEquals(p, MonitorPrefs.fromJson(p.toJson()))
        // Old settings files have none of the keys: widgets stay off.
        assertEquals(d, MonitorPrefs.fromJson("{\"intervalSec\":2}"))
        assertEquals(2, MonitorPrefs.fromJson("{\"widgetIntervalSec\":3}").widgetIntervalSec)
    }

    @Test
    fun consentCountsOnlyOnTheInstallThatGaveIt() {
        val here = 1_700_000_000_000L
        val on = d.copy(widgetsEnabled = true, widgetsAccepted = true, widgetsConsentAt = here, widgetIntervalSec = 5, widgetMapAt = here)
        // Same install (also after an update): unchanged.
        assertEquals(on, on.forInstall(here))
        assertFalse(on.widgetMapStale(here))
        // Restored to another phone, or reinstalled: off, and the disclaimer comes again. Other settings stay.
        val restored = on.forInstall(here + 1)
        assertFalse(restored.widgetsOn)
        assertFalse(restored.widgetsAccepted)
        assertEquals(0L, restored.widgetsConsentAt)
        assertEquals(5, restored.widgetIntervalSec)
        // A consent saved by 0.2.0 builds without the install time doesn't count either.
        assertFalse(on.copy(widgetsConsentAt = 0).forInstall(here).widgetsAccepted)
        // Never accepted: no consent to clear; only the map's install is noted.
        assertEquals(d.copy(widgetMapAt = here), d.forInstall(here))
    }

    @Test
    fun widgetMapFromAnotherInstallIsStaleWithoutConsentToo() {
        val here = 1_700_000_000_000L
        // Widgets placed and set up on another install, never switched on: no consent, but a map.
        val restored = d.copy(widgetMapAt = here - 1)
        assertTrue(restored.widgetMapStale(here))
        // Settings from before the marker existed count as another install too.
        assertTrue(d.widgetMapStale(here))
        // Once checked, the map belongs here, also after app updates.
        val checked = restored.forInstall(here)
        assertFalse(checked.widgetMapStale(here))
        assertFalse(checked.widgetsOn)
        assertEquals(checked, MonitorPrefs.fromJson(checked.toJson()))
    }
}
