package com.asnidev.sysreadoutmonitor.widget

import com.asnidev.sysreadoutmonitor.widget.NotifKind.READOUT
import com.asnidev.sysreadoutmonitor.widget.NotifKind.SERVICE
import com.asnidev.sysreadoutmonitor.widget.NotifKind.STATUS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnchorTest {

    @Test
    fun everyCombination() {
        for (status in listOf(false, true)) for (readout in listOf(false, true)) for (widgets in listOf(false, true)) {
            val anchor = Anchor.anchor(status, readout, widgets)
            val wanted = Anchor.wanted(status, readout, widgets)
            val expected = when {
                readout -> READOUT
                status -> STATUS
                widgets -> SERVICE
                else -> null
            }
            assertEquals("$status $readout $widgets", expected, anchor)
            assertEquals(anchor, Anchor.of(wanted))
            // One notification per type that is on; the minimal one only when nothing else shows.
            assertEquals(status, STATUS in wanted)
            assertEquals(readout, READOUT in wanted)
            assertEquals(widgets && !status && !readout, SERVICE in wanted)
        }
    }

    @Test
    fun statusThenReadout() {
        // a only.
        val a = Anchor.plan(emptySet(), null, setOf(STATUS))
        assertEquals(PostPlan(STATUS, emptyList(), emptyList()), a)
        // b on: b becomes the anchor, a is posted again (Android cancelled it with the id change).
        val ab = Anchor.plan(setOf(STATUS), STATUS, setOf(STATUS, READOUT))
        assertEquals(PostPlan(READOUT, listOf(STATUS), emptyList()), ab)
        // Nothing changes: nothing to do.
        assertEquals(PostPlan(null, emptyList(), emptyList()), Anchor.plan(setOf(STATUS, READOUT), READOUT, setOf(STATUS, READOUT)))
    }

    @Test
    fun readoutOffWhileStatusOn() {
        // a takes over as the anchor; b is cancelled; a needs no extra notify (startForeground posts it).
        val p = Anchor.plan(setOf(STATUS, READOUT), READOUT, setOf(STATUS))
        assertEquals(PostPlan(STATUS, emptyList(), listOf(READOUT)), p)
    }

    @Test
    fun statusOnWhileReadoutIsTheAnchor() {
        val p = Anchor.plan(setOf(READOUT), READOUT, setOf(READOUT, STATUS))
        assertEquals(PostPlan(null, listOf(STATUS), emptyList()), p)
        assertEquals(PostPlan(null, emptyList(), listOf(STATUS)), Anchor.plan(setOf(READOUT, STATUS), READOUT, setOf(READOUT)))
    }

    @Test
    fun widgetsOnlyAndAllOff() {
        assertEquals(PostPlan(SERVICE, emptyList(), emptyList()), Anchor.plan(emptySet(), null, setOf(SERVICE)))
        // Widgets only, then the readout on: the minimal one goes.
        assertEquals(PostPlan(READOUT, emptyList(), listOf(SERVICE)), Anchor.plan(setOf(SERVICE), SERVICE, setOf(READOUT)))
        // The readout off again with widgets on: back to the minimal one.
        assertEquals(PostPlan(SERVICE, emptyList(), listOf(READOUT)), Anchor.plan(setOf(READOUT), READOUT, setOf(SERVICE)))
        // All off: no anchor (the service stops), everything cancelled.
        val off = Anchor.plan(setOf(STATUS, READOUT), READOUT, emptySet())
        assertNull(off.startForeground)
        assertEquals(listOf(STATUS, READOUT), off.cancel)
    }

    @Test
    fun idsAndTags() {
        assertEquals(0x5244, READOUT.id)
        assertEquals(0x5245, STATUS.id)
        assertEquals(0x5246, SERVICE.id)
        assertEquals(Channels.READOUT, READOUT.channel)
        assertEquals("widgets", Channels.READOUT)
        assertEquals(STATUS, NotifKind.byTag("status"))
        assertNull(NotifKind.byTag("STATUS"))
        assertNull(NotifKind.byTag(null))
    }
}
