package com.asnidev.sysreadoutmonitor.page

import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageOrderTest {

    private val d = MonitorPrefs()
    private val defaultTabs = listOf("sys", "cpu", "mem", "power", "net", "scan", "apps", "sensors", "storage", "journal", "shell")

    @Test
    fun orderHasEveryPageButConf() {
        assertEquals(defaultTabs, PageOrder.order(d).map { it.tab })
        assertEquals(PageOrder.order(d), PageOrder.shown(d))
        assertFalse(Page.CONF in PageOrder.order(d.copy(order = listOf("conf", "net"))))
    }

    @Test
    fun pagesHideAndShowButConfStays() {
        val hidden = PageOrder.toggle(d, Page.APPS)
        assertEquals(setOf("apps"), hidden.hidden)
        assertFalse(Page.APPS in Page.arrange(hidden.order, hidden.hidden))
        assertFalse(Page.APPS in PageOrder.shown(hidden))
        assertTrue(Page.APPS in PageOrder.order(hidden))
        assertEquals(d.hidden, PageOrder.toggle(hidden, Page.APPS).hidden)
        assertEquals(d, PageOrder.toggle(d, Page.CONF))
        assertFalse(PageOrder.canHide(d, Page.CONF))
    }

    @Test
    fun theLastShownPageCannotBeHidden() {
        val onlyNet = d.copy(hidden = defaultTabs.toSet() - "net")
        assertEquals(listOf(Page.NET), PageOrder.shown(onlyNet))
        assertFalse(PageOrder.canHide(onlyNet, Page.NET))
        assertEquals(onlyNet, PageOrder.toggle(onlyNet, Page.NET))
        // A hidden page can always be shown again; then both can be hidden.
        assertFalse(PageOrder.canHide(onlyNet, Page.CPU))
        val two = PageOrder.toggle(onlyNet, Page.CPU)
        assertEquals(listOf(Page.CPU, Page.NET), PageOrder.shown(two))
        assertTrue(PageOrder.canHide(two, Page.NET))
        assertTrue(PageOrder.canHide(two, Page.CPU))
        assertTrue(PageOrder.canHide(d, Page.SYS))
    }

    @Test
    fun everythingHiddenInOldSettingsShowsSys() {
        // Stored before the rule existed: the tab strip shows sys, and sys can't be hidden.
        val none = d.copy(hidden = defaultTabs.toSet())
        assertEquals(listOf(Page.SYS), PageOrder.shown(none))
        assertFalse(PageOrder.canHide(none, Page.SYS))
        assertEquals(none, PageOrder.toggle(none, Page.SYS))
        assertEquals(listOf(Page.CPU), PageOrder.shown(PageOrder.toggle(none, Page.CPU)))
    }

    @Test
    fun showIsTheUndoOfAHide() {
        val hidden = PageOrder.toggle(d, Page.APPS)
        assertEquals(d, PageOrder.show(hidden, Page.APPS))
        // Not a toggle: a page already shown stays shown.
        assertEquals(d, PageOrder.show(d, Page.APPS))
        assertEquals(d, PageOrder.show(d, Page.CONF))
    }

    @Test
    fun movingAPageKeepsHiddenOnesInPlace() {
        val p = PageOrder.moveBy(d.copy(hidden = setOf("mem")), Page.POWER, -1)
        assertEquals(listOf("sys", "cpu", "power", "mem", "net", "scan", "apps", "sensors", "storage", "journal", "shell"), p.order)
        assertEquals(listOf(Page.SYS, Page.CPU, Page.POWER, Page.NET), Page.arrange(p.order, p.hidden).take(4))
        // Already first or last: nothing to do.
        assertEquals(d, PageOrder.moveBy(d, Page.SYS, -1))
        assertEquals(d, PageOrder.moveBy(d, Page.SHELL, 1))
        assertEquals(d, PageOrder.moveBy(d, Page.CONF, -1))
    }

    @Test
    fun dragMovesToAnIndex() {
        val p = PageOrder.move(d, Page.SHELL, 0)
        assertEquals(listOf("shell") + defaultTabs.dropLast(1), p.order)
        val q = PageOrder.move(d, Page.SYS, 3)
        assertEquals(listOf("cpu", "mem", "power", "sys"), q.order.take(4))
        // Clamped to the list; the same place changes nothing; conf is not in the list.
        assertEquals(defaultTabs.drop(1) + "sys", PageOrder.move(d, Page.SYS, 99).order)
        assertEquals(PageOrder.move(d, Page.NET, 0), PageOrder.move(d, Page.NET, -5))
        assertEquals(d, PageOrder.move(d, Page.NET, 4))
        assertEquals(d, PageOrder.move(d, Page.CONF, 0))
        // A drag down and back up gives the default order again.
        assertEquals(defaultTabs, PageOrder.move(q, Page.SYS, 0).order)
    }
}
