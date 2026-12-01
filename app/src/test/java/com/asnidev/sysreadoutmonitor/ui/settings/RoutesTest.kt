package com.asnidev.sysreadoutmonitor.ui.settings

import com.asnidev.sysreadoutmonitor.data.Feature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutesTest {

    @Test
    fun everyRouteParsesFromItsPath() {
        Route.entries.forEach { assertEquals(it, Route.parse(it.path)) }
        assertEquals(17, Route.entries.size)
        assertEquals(Route.entries.size, Route.entries.map { it.path }.toSet().size)
    }

    @Test
    fun unknownOrEmptyGivesTheCategoryList() {
        listOf(null, "", "/", "conf", "display/x", "notifications/status/value/more", "x".repeat(500)).forEach {
            assertEquals(it, Route.ROOT, Route.parse(it))
        }
    }

    @Test
    fun parseIsLenientAboutSlashesSpacesAndCase() {
        assertEquals(Route.DISPLAY_PAGES, Route.parse("/display/pages/"))
        assertEquals(Route.ABOUT, Route.parse(" About "))
    }

    @Test
    fun parents() {
        assertNull(Route.ROOT.parent)
        assertEquals(Route.ROOT, Route.DISPLAY.parent)
        assertEquals(Route.DISPLAY, Route.DISPLAY_PAGES.parent)
        assertEquals(Route.NOTIFICATIONS_STATUS, Route.NOTIFICATIONS_STATUS_VALUE.parent)
        assertEquals(Route.BACKGROUND, Route.BACKGROUND_CONSENT.parent)
        // Every route reaches the root.
        Route.entries.forEach { assertEquals(it.name, Route.ROOT, Route.stackFor(it).first()) }
    }

    @Test
    fun stackGoesFromTheRootDownToTheRoute() {
        assertEquals(listOf(Route.ROOT), Route.stackFor(Route.ROOT))
        assertEquals(listOf(Route.ROOT, Route.ABOUT), Route.stackFor(Route.ABOUT))
        assertEquals(
            listOf(Route.ROOT, Route.NOTIFICATIONS, Route.NOTIFICATIONS_READOUT, Route.NOTIFICATIONS_READOUT_VALUES),
            Route.stackFor(Route.NOTIFICATIONS_READOUT_VALUES),
        )
        assertEquals(listOf(Route.ROOT, Route.ACCESS, Route.ACCESS_SHIZUKU), Route.stackFor(Route.parse("access/shizuku")))
    }

    @Test
    fun features() {
        assertEquals(Feature.WIDGETS, Route.feature("widgets"))
        assertEquals(Feature.STATUS, Route.feature("STATUS"))
        assertEquals(Feature.READOUT, Route.feature("readout"))
        assertNull(Route.feature(null))
        assertNull(Route.feature(""))
        assertNull(Route.feature("shell"))
    }

    @Test
    fun onlyTheScreensWithTheLiveShizukuStateHoldIt() {
        assertEquals(setOf(Route.ACCESS, Route.ACCESS_SHIZUKU, Route.DNS), Route.entries.filter { it.needsShizuku }.toSet())
    }

    @Test
    fun everyRouteAndFeatureHasItsOwnLinkUri() {
        val uris = Route.entries.flatMap { r -> (Feature.entries + null).map { f -> Route.linkUri(r, f) } }
        assertEquals(uris.size, uris.toSet().size)
        assertEquals("srm-settings://open/", Route.linkUri(Route.ROOT, null))
        assertEquals("srm-settings://open/access/shizuku", Route.linkUri(Route.ACCESS_SHIZUKU, null))
        assertEquals("srm-settings://open/background/consent?feature=widgets", Route.linkUri(Route.BACKGROUND_CONSENT, Feature.WIDGETS))
    }
}
