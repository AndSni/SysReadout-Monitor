package com.asnidev.sysreadoutmonitor.page

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageTest {

    private val all = Page.entries.map { it.tab }.toSet()

    @Test
    fun defaultOrder() {
        assertEquals(Page.entries.toList(), Page.arrange(emptyList(), emptySet()))
    }

    @Test
    fun userOrderFirstThenTheRestInDefaultOrder() {
        val pages = Page.arrange(listOf("journal", "cpu", "nonsense"), setOf("apps"))
        assertEquals(
            listOf(Page.JOURNAL, Page.CPU, Page.SYS, Page.MEM, Page.POWER, Page.NET, Page.SCAN, Page.SENSORS, Page.STORAGE, Page.SHELL),
            pages,
        )
    }

    @Test
    fun theOldSettingsPageIsGone() {
        assertNull(Page.byTab("conf"))
        assertTrue(Page.entries.none { it.tab == "conf" })
        // An old order or hidden set with "conf" still works: the name is skipped.
        assertEquals(listOf(Page.NET) + (Page.entries - Page.NET), Page.arrange(listOf("conf", "net"), setOf("conf")))
    }

    @Test
    fun neverEmpty() {
        assertEquals(listOf(Page.SYS), Page.arrange(emptyList(), all))
        assertEquals(listOf(Page.SYS), Page.arrange(listOf("journal", "conf"), all + "conf"))
        assertEquals(listOf(Page.SHELL), Page.arrange(emptyList(), all - "shell"))
    }
}
