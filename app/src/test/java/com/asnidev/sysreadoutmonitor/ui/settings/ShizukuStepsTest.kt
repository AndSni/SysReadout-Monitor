package com.asnidev.sysreadoutmonitor.ui.settings

import com.asnidev.sysreadoutmonitor.monitor.ShizukuState
import com.asnidev.sysreadoutmonitor.ui.settings.StepStatus.DONE
import com.asnidev.sysreadoutmonitor.ui.settings.StepStatus.LOCKED
import com.asnidev.sysreadoutmonitor.ui.settings.StepStatus.NEXT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuStepsTest {

    private fun statuses(state: ShizukuState, accessMissing: Boolean = false) =
        ShizukuSteps.steps(state, accessMissing).map { it.status }

    @Test
    fun everyStateGivesItsSteps() {
        val expected = mapOf(
            ShizukuState.OFF to listOf(LOCKED, LOCKED, LOCKED, LOCKED),
            ShizukuState.NOT_INSTALLED to listOf(NEXT, LOCKED, LOCKED, LOCKED),
            ShizukuState.UNSUPPORTED to listOf(NEXT, LOCKED, LOCKED, LOCKED),
            ShizukuState.NOT_RUNNING to listOf(DONE, NEXT, LOCKED, LOCKED),
            ShizukuState.NO_PERMISSION to listOf(DONE, DONE, NEXT, LOCKED),
            ShizukuState.CONNECTING to listOf(DONE, DONE, DONE, DONE),
            ShizukuState.FAILING to listOf(DONE, DONE, DONE, DONE),
            ShizukuState.READY to listOf(DONE, DONE, DONE, DONE),
        )
        assertEquals(ShizukuState.entries.toSet(), expected.keys)
        expected.forEach { (state, steps) -> assertEquals(state.name, steps, statuses(state)) }
        assertEquals(ShizukuStep.entries, ShizukuSteps.steps(ShizukuState.READY, false).map { it.step })
    }

    @Test
    fun step4WaitsForShizukuThenAsksForTheMissingAccess() {
        assertEquals(listOf(DONE, DONE, DONE, NEXT), statuses(ShizukuState.READY, accessMissing = true))
        assertEquals(LOCKED, statuses(ShizukuState.NO_PERMISSION, accessMissing = true)[3])
        assertEquals(LOCKED, statuses(ShizukuState.NOT_RUNNING, accessMissing = true)[3])
    }

    @Test
    fun everyStateHasItsWord() {
        val words = mapOf(
            ShizukuState.READY to "Connected",
            ShizukuState.CONNECTING to "Connecting",
            ShizukuState.NOT_INSTALLED to "Not installed",
            ShizukuState.NOT_RUNNING to "Installed, not running",
            ShizukuState.UNSUPPORTED to "Too old (needs version 11 or newer)",
            ShizukuState.NO_PERMISSION to "Running, not allowed yet",
            ShizukuState.FAILING to "Helper keeps failing",
            ShizukuState.OFF to "Off",
        )
        assertEquals(ShizukuState.entries.toSet(), words.keys)
        words.forEach { (state, word) -> assertEquals(word, ShizukuSteps.statusWord(state, isSui = false)) }
        assertEquals("Connected (Sui, root)", ShizukuSteps.statusWord(ShizukuState.READY, isSui = true))
        assertEquals("Off", ShizukuSteps.statusWord(ShizukuState.OFF, isSui = true))
        assertTrue(ShizukuSteps.connected(ShizukuState.READY))
        assertFalse(ShizukuSteps.connected(ShizukuState.CONNECTING))
    }

    @Test
    fun theButtonBelongsToTheNextStep() {
        assertEquals(ShizukuAction.INSTALL, ShizukuSteps.action(ShizukuState.NOT_INSTALLED, false))
        assertEquals(ShizukuAction.UPDATE, ShizukuSteps.action(ShizukuState.UNSUPPORTED, false))
        assertEquals(ShizukuAction.OPEN_APP, ShizukuSteps.action(ShizukuState.NOT_RUNNING, false))
        assertEquals(ShizukuAction.ALLOW, ShizukuSteps.action(ShizukuState.NO_PERMISSION, false))
        assertEquals(ShizukuAction.RESTART_HELPER, ShizukuSteps.action(ShizukuState.FAILING, false))
        assertEquals(ShizukuAction.GRANT_ACCESS, ShizukuSteps.action(ShizukuState.READY, true))
        assertNull(ShizukuSteps.action(ShizukuState.READY, false))
        assertNull(ShizukuSteps.action(ShizukuState.OFF, true))
        // Each step button sits on the step marked Next.
        ShizukuState.entries.forEach { state ->
            listOf(false, true).forEach { missing ->
                val action = ShizukuSteps.action(state, missing) ?: return@forEach
                val step = ShizukuSteps.actionStep(action) ?: return@forEach
                val status = ShizukuSteps.steps(state, missing).first { it.step == step }.status
                assertEquals("$state $missing", NEXT, status)
            }
        }
        assertNull(ShizukuSteps.actionStep(ShizukuAction.RESTART_HELPER))
    }
}
