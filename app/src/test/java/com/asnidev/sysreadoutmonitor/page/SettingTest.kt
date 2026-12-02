package com.asnidev.sysreadoutmonitor.page

import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingTest {

    private val d = MonitorPrefs()

    @Test
    fun everySettingFlipsAndBack() {
        Setting.entries.forEach { s ->
            val flipped = s.set(d, !s.get(d))
            assertEquals(s.name, !s.get(d), s.get(flipped))
            assertEquals(s.name, d, s.set(flipped, s.get(d)))
        }
    }

    @Test
    fun keysAreStableAndUnique() {
        assertEquals(Setting.entries.size, Setting.entries.map { it.key }.toSet().size)
        assertEquals("remember_page", Setting.REMEMBER_PAGE.key)
        assertEquals("logcat_warnings", Setting.LOGCAT_WARNINGS.key)
    }
}
