package com.asnidev.sysreadoutmonitor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsentTest {

    private val d = MonitorPrefs()
    private val here = 1_796_127_603_028L
    private val now = 1_800_000_000_123L
    private val accepted = Consent.accept(d, Feature.WIDGETS, here, now)

    @Test
    fun switchOnWithoutConsentNeedsIt() {
        Feature.entries.forEach { f ->
            assertEquals(SwitchResult.NeedsConsent(f), Consent.switch(d, f, true))
        }
    }

    @Test
    fun switchOnWithConsentApplies() {
        val status = Consent.switch(accepted, Feature.STATUS, true)
        assertEquals(SwitchResult.Applied(accepted.copy(statusOn = true)), status)
        val readout = Consent.switch(accepted, Feature.READOUT, true)
        assertEquals(SwitchResult.Applied(accepted.copy(readoutOn = true)), readout)
        val widgets = Consent.switch(accepted.copy(widgetsEnabled = false), Feature.WIDGETS, true)
        assertEquals(SwitchResult.Applied(accepted), widgets)
    }

    @Test
    fun offAlwaysApplies() {
        val on = d.copy(widgetsEnabled = true, readoutOn = true, statusOn = true)
        assertEquals(SwitchResult.Applied(on.copy(widgetsEnabled = false)), Consent.switch(on, Feature.WIDGETS, false))
        assertEquals(SwitchResult.Applied(on.copy(statusOn = false)), Consent.switch(on, Feature.STATUS, false))
        assertEquals(SwitchResult.Applied(on.copy(readoutOn = false)), Consent.switch(on, Feature.READOUT, false))
        val all = accepted.copy(readoutOn = true, statusOn = true)
        val off = Consent.allOff(all)
        assertFalse(off.anyFeatureOn)
        assertTrue(off.consentCurrent)
    }

    @Test
    fun acceptSetsTheConsentAndSwitchesTheFeatureOn() {
        assertTrue(accepted.backgroundAccepted)
        assertEquals(MonitorPrefs.CONSENT_VERSION, accepted.consentVersion)
        assertEquals(here, accepted.consentAt)
        assertEquals(now, accepted.consentAcceptedMs)
        assertTrue(accepted.widgetsEnabled)
        assertFalse(accepted.readoutOn)
        assertFalse(accepted.statusOn)
        assertTrue(accepted.consentCurrent)
        assertTrue(accepted.serviceWanted)
        assertTrue(Consent.accept(d, Feature.STATUS, here, now).statusOn)
        assertTrue(Consent.accept(d, Feature.READOUT, here, now).readoutOn)
        // The consent belongs to this install.
        assertEquals(accepted.copy(widgetMapAt = here), accepted.forInstall(here))
    }

    @Test
    fun withdrawKeepsTheValues() {
        val on = accepted.copy(
            readoutOn = true, statusOn = true, notifyMetrics = listOf("cpu"), statusMetric = "bat",
            widgetIntervalSec = 30, readoutLock = ReadoutLock.SHOW, statusLock = StatusLock.SHOW, widgetMapAt = here,
        )
        val w = Consent.withdraw(on)
        assertFalse(w.backgroundAccepted)
        assertEquals(0, w.consentVersion)
        assertEquals(0L, w.consentAt)
        assertEquals(0L, w.consentAcceptedMs)
        assertFalse(w.anyFeatureOn)
        assertFalse(w.serviceWanted)
        assertEquals(listOf("cpu"), w.notifyMetrics)
        assertEquals("bat", w.statusMetric)
        assertEquals(30, w.widgetIntervalSec)
        assertEquals(ReadoutLock.SHOW, w.readoutLock)
        assertEquals(StatusLock.SHOW, w.statusLock)
        assertEquals(here, w.widgetMapAt)
        assertTrue(Consent.switch(w, Feature.WIDGETS, true) is SwitchResult.NeedsConsent)
    }

    @Test
    fun anOlderConsentVersionNeedsConsent() {
        // Not possible after the migration (0.2.0 counts as version 1), but a later text version works like this.
        val old = d.copy(backgroundAccepted = true, consentVersion = 0, consentAt = here)
        assertEquals(SwitchResult.NeedsConsent(Feature.READOUT), Consent.switch(old, Feature.READOUT, true))
    }
}
