package com.asnidev.sysreadoutmonitor.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessStateTest {

    @Test
    fun blockedOnlyAfterAskingWithoutRationale() {
        // Never asked: Android gives no rationale either, but the dialog still shows.
        assertFalse(AccessState.blockedForever(asked = false, granted = false, rationale = false))
        // First refusal: Android gives a rationale; the dialog shows once more.
        assertFalse(AccessState.blockedForever(asked = true, granted = false, rationale = true))
        // Second refusal or "Don't ask again".
        assertTrue(AccessState.blockedForever(asked = true, granted = false, rationale = false))
        // Granted is never blocked.
        assertFalse(AccessState.blockedForever(asked = true, granted = true, rationale = false))
    }

    @Test
    fun rowsAndCount() {
        val granted = setOf(AccessItem.USAGE, AccessItem.LOCATION, AccessItem.PHONE, AccessItem.BLUETOOTH, AccessItem.POST_NOTIFICATIONS)
        val rows = AccessState.rows(
            granted = { it in granted },
            dialog = { it != AccessItem.USAGE && it != AccessItem.NOTIFICATIONS },
            asked = { it == AccessItem.NEARBY || it == AccessItem.ACTIVITY || it == AccessItem.NOTIFICATIONS },
            rationale = { it == AccessItem.ACTIVITY },
        )
        assertEquals(8, rows.size)
        assertEquals(AccessItem.entries, rows.map { it.item })
        assertEquals("5 of 8 granted", AccessState.summary(rows))
        val by = rows.associateBy { it.item }
        // Asked, refused, no rationale: only Android's settings can grant it now.
        assertTrue(by.getValue(AccessItem.NEARBY).blockedForever)
        assertEquals(GrantAction.OPEN_SETTINGS, by.getValue(AccessItem.NEARBY).action)
        // Refused once, with a rationale: the dialog again.
        assertFalse(by.getValue(AccessItem.ACTIVITY).blockedForever)
        assertEquals(GrantAction.GRANT, by.getValue(AccessItem.ACTIVITY).action)
        // Special access opens a system screen: never blocked, even after asking.
        assertFalse(by.getValue(AccessItem.NOTIFICATIONS).blockedForever)
        assertEquals(GrantAction.GRANT, by.getValue(AccessItem.NOTIFICATIONS).action)
        // Granted: no button, the word says so.
        assertNull(by.getValue(AccessItem.USAGE).action)
        assertEquals("Granted", by.getValue(AccessItem.USAGE).status)
        assertEquals("Not granted", by.getValue(AccessItem.NEARBY).status)
    }

    @Test
    fun summaryCounts() {
        assertEquals("0 of 0 granted", AccessState.summary(emptyList()))
        val all = AccessItem.entries.map { AccessRow(it, granted = true, blockedForever = false) }
        assertEquals("8 of 8 granted", AccessState.summary(all))
    }

    @Test
    fun step4NeedsUsageOrNotificationAccess() {
        val all = AccessItem.entries.map { AccessRow(it, granted = true, blockedForever = false) }
        assertFalse(specialAccessMissing(all))
        assertTrue(specialAccessMissing(all.map { if (it.item == AccessItem.NOTIFICATIONS) it.copy(granted = false) else it }))
        // A missing runtime permission is not step 4's business.
        assertFalse(specialAccessMissing(all.map { if (it.item == AccessItem.PHONE) it.copy(granted = false) else it }))
    }

    @Test
    fun dnsStates() {
        assertEquals(DnsState.OFF, DnsState.of(switchedOn = false, running = true))
        assertEquals(DnsState.RUNNING, DnsState.of(switchedOn = true, running = true))
        assertEquals(DnsState.NOT_RUNNING, DnsState.of(switchedOn = true, running = false))
    }
}
