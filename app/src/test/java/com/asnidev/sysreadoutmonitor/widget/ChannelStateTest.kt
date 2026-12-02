package com.asnidev.sysreadoutmonitor.widget

import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelStateTest {

    @Test
    fun states() {
        assertEquals(ChannelState.OK, ChannelState.of(true, NotificationManager.IMPORTANCE_LOW))
        assertEquals(ChannelState.OK, ChannelState.of(true, NotificationManager.IMPORTANCE_DEFAULT))
        assertEquals(ChannelState.HIDDEN, ChannelState.of(true, NotificationManager.IMPORTANCE_MIN))
        assertEquals(ChannelState.HIDDEN, ChannelState.of(true, NotificationManager.IMPORTANCE_NONE))
        assertEquals(ChannelState.MISSING, ChannelState.of(true, null))
        // The app switch wins over everything.
        assertEquals(ChannelState.APP_BLOCKED, ChannelState.of(false, NotificationManager.IMPORTANCE_LOW))
        assertEquals(ChannelState.APP_BLOCKED, ChannelState.of(false, null))
    }
}
