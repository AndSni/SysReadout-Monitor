package com.asnidev.sysreadoutmonitor.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchGuardTest {

    @Test
    fun obscuredFlags() {
        // MotionEvent.FLAG_WINDOW_IS_OBSCURED = 0x1, FLAG_WINDOW_IS_PARTIALLY_OBSCURED = 0x2.
        assertTrue(Obscured.of(0x1))
        assertTrue(Obscured.of(0x2))
        assertTrue(Obscured.of(0x3 or 0x40))
        assertFalse(Obscured.of(0))
        assertFalse(Obscured.of(0x40))
    }
}
