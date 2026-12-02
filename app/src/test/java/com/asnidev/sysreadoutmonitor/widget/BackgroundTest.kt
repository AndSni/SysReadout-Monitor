package com.asnidev.sysreadoutmonitor.widget

import android.os.Build
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.ReadoutLock
import com.asnidev.sysreadoutmonitor.data.SwitchResult
import com.asnidev.sysreadoutmonitor.ui.settings.BackgroundText
import com.asnidev.sysreadoutmonitor.ui.settings.ConsentText
import com.asnidev.sysreadoutmonitor.ui.settings.ReadoutText
import com.asnidev.sysreadoutmonitor.ui.settings.Route
import com.asnidev.sysreadoutmonitor.ui.settings.dismissedText
import com.asnidev.sysreadoutmonitor.ui.settings.placedText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundTest {

    private val d = MonitorPrefs()
    private val consented = d.copy(backgroundAccepted = true, consentVersion = MonitorPrefs.CONSENT_VERSION)

    @Test
    fun aSwitchWithoutConsentOpensTheConsentScreen() {
        assertEquals(Route.BACKGROUND_CONSENT, Background.routeFor(SwitchResult.NeedsConsent(Feature.WIDGETS)))
        assertNull(Background.routeFor(SwitchResult.Applied(d)))
        assertEquals(Route.BACKGROUND, Route.BACKGROUND_CONSENT.parent)
    }

    @Test
    fun statusCard() {
        assertEquals(ServiceStatus.OFF, Background.status(d, running = false))
        // A feature on without the consent (debug state) never runs: off, not "not running".
        assertEquals(ServiceStatus.OFF, Background.status(d.copy(widgetsEnabled = true), running = false))
        assertEquals(ServiceStatus.OFF, Background.status(consented, running = true))
        assertEquals(ServiceStatus.RUNNING, Background.status(consented.copy(readoutOn = true), running = true))
        assertEquals(ServiceStatus.NOT_RUNNING, Background.status(consented.copy(widgetsEnabled = true), running = false))
        assertEquals("Running · every 5 s", BackgroundText.status(ServiceStatus.RUNNING, 5))
        assertEquals("Switched on, not running", BackgroundText.summary(ServiceStatus.NOT_RUNNING, 2))
        assertEquals("Off", BackgroundText.summary(ServiceStatus.OFF, 2))
    }

    @Test
    fun onlyNotificationFeaturesAskForThePermission() {
        val t = Build.VERSION_CODES.TIRAMISU
        // Decision D4: widgets alone never ask.
        assertFalse(Background.needsNotificationPermission(Feature.WIDGETS, t, notificationsEnabled = false))
        assertTrue(Background.needsNotificationPermission(Feature.READOUT, t, notificationsEnabled = false))
        assertTrue(Background.needsNotificationPermission(Feature.STATUS, t + 3, notificationsEnabled = false))
        assertFalse(Background.needsNotificationPermission(Feature.READOUT, t, notificationsEnabled = true))
        assertFalse(Background.needsNotificationPermission(Feature.READOUT, t - 1, notificationsEnabled = false))
    }

    @Test
    fun featuresOnInListOrder() {
        assertEquals(emptyList<Feature>(), Background.featuresOn(d))
        assertEquals(
            listOf(Feature.WIDGETS, Feature.STATUS, Feature.READOUT),
            Background.featuresOn(d.copy(readoutOn = true, widgetsEnabled = true, statusOn = true)),
        )
        assertEquals("Permanent readout", Background.title(Feature.READOUT))
    }

    @Test
    fun texts() {
        assertTrue(Background.BATTERY_COST.contains("0.7 %"))
        assertTrue(Background.BATTERY_COST.contains("0.3 %"))
        assertTrue(ConsentText.points(5).any { it.contains("every 5 s") })
        assertTrue(ConsentText.block(Feature.WIDGETS)!!.startsWith("For widgets"))
        assertNull(ConsentText.block(null))
        assertEquals("1 widget placed", placedText(1))
        assertEquals("3 widgets placed", placedText(3))
        assertNull(dismissedText(""))
        assertTrue(dismissedText("readout")!!.contains("readout"))
        // Security review M1: the private mode is named for what it does.
        assertEquals("Phone setting decides", ReadoutText.lock(ReadoutLock.NO_VALUES))
        assertEquals("Hide", ReadoutText.lock(ReadoutLock.HIDE))
        assertEquals("Show values", ReadoutText.lock(ReadoutLock.SHOW))
        assertTrue(ReadoutText.lockNote(ReadoutLock.NO_VALUES)!!.contains("unless your phone hides"))
        assertNull(ReadoutText.lockNote(ReadoutLock.HIDE))
    }
}
