package com.asnidev.sysreadoutmonitor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonitorPrefsTest {

    private val d = MonitorPrefs()
    private val here = 1_796_127_603_028L

    /** Written by 0.1.4 (its toJson keys), with the conf page as the last page. */
    private val v014 = """
        {"intervalSec":5,"order":["cpu","sys","conf"],"hidden":["apps","conf"],"lastPage":"conf",
        "rememberPage":true,"banner":false,"textSp":14.5,"resolveHosts":false,"dnsVpn":true,
        "logcatWarnings":true,"notifTitles":true,"evSystem":false,"evApps":true,"evServices":false,
        "evScreen":true,"evProcs":false,"evConns":true,"evDns":false,"evNotif":true,"evLogcat":false}
    """.trimIndent()

    /** Written by 0.2.0 on the emulator: widgets accepted and on (copied from its settings file). */
    private val v020On = """
        {"intervalSec":2,"order":[],"hidden":[],"lastPage":"sys","rememberPage":false,"banner":true,"textSp":12,
        "resolveHosts":true,"dnsVpn":false,"logcatWarnings":false,"notifTitles":false,"evSystem":true,"evApps":true,
        "evServices":true,"evScreen":true,"evProcs":true,"evConns":true,"evDns":true,"evNotif":true,"evLogcat":true,
        "widgetsEnabled":true,"widgetsAccepted":true,"widgetIntervalSec":2,"widgetWakeLock":false,"widgetLockHide":true,
        "notifyMetrics":["bat","mem","clock","screen","bat_ma"],"widgetsConsentAt":1796127603028,"widgetMapAt":1796127603028}
    """.trimIndent()

    private fun v020(enabled: Boolean, accepted: Boolean, lockHide: Boolean = true) = """
        {"intervalSec":2,"widgetsEnabled":$enabled,"widgetsAccepted":$accepted,"widgetIntervalSec":10,
        "widgetWakeLock":true,"widgetLockHide":$lockHide,"notifyMetrics":["cpu","bat"],
        "widgetsConsentAt":${if (accepted) here else 0},"widgetMapAt":$here}
    """.trimIndent()

    private val all = d.copy(
        intervalSec = 5, order = listOf("cpu", "sys"), hidden = setOf("apps"), lastPage = "net",
        rememberPage = true, banner = false, textSp = 15.5f, dnsVpn = true,
        backgroundAccepted = true, consentVersion = 1, consentAt = here, consentAcceptedMs = 1_800_000_000_123,
        widgetsEnabled = true, widgetIntervalSec = 10, widgetWakeLock = true,
        readoutOn = true, notifyMetrics = listOf("cpu", "temp_max"), readoutLock = ReadoutLock.SHOW,
        statusOn = true, statusMetric = "bat", statusInvertCritical = false, statusLock = StatusLock.SHOW,
        dismissedNotice = "status", widgetMapAt = here,
    )

    @Test
    fun defaults() {
        assertFalse(d.backgroundAccepted)
        assertEquals(0, d.consentVersion)
        assertFalse(d.anyFeatureOn)
        assertFalse(d.serviceWanted)
        assertFalse(d.widgetsOn)
        assertEquals(listOf("bat", "mem", "clock"), d.notifyMetrics)
        assertEquals(ReadoutLock.HIDE, d.readoutLock)
        assertEquals(StatusLock.HIDE, d.statusLock)
        assertEquals("mem", d.statusMetric)
        assertTrue(d.statusInvertCritical)
        assertEquals("", d.dismissedNotice)
    }

    @Test
    fun roundTripWithAllNewFields() {
        assertEquals(all, MonitorPrefs.fromJson(all.toJson()))
        assertEquals(d, MonitorPrefs.fromJson(d.toJson()))
        ReadoutLock.entries.forEach { l -> assertEquals(l, MonitorPrefs.fromJson(d.copy(readoutLock = l).toJson()).readoutLock) }
        StatusLock.entries.forEach { l -> assertEquals(l, MonitorPrefs.fromJson(d.copy(statusLock = l).toJson()).statusLock) }
    }

    @Test
    fun oldKeysAreNotWritten() {
        val json = all.toJson()
        assertFalse(json.contains("widgetsAccepted"))
        assertFalse(json.contains("widgetLockHide"))
        assertTrue(json.contains("\"widgetsConsentAt\""))
        assertTrue(json.contains("\"consentVersion\""))
    }

    @Test
    fun from014EverythingInTheBackgroundIsOff() {
        val p = MonitorPrefs.fromJson(v014)
        assertEquals(
            d.copy(
                intervalSec = 5, order = listOf("cpu", "sys"), hidden = setOf("apps"), lastPage = "",
                rememberPage = true, banner = false, textSp = 14.5f, resolveHosts = false, dnsVpn = true,
                logcatWarnings = true, notifTitles = true, evSystem = false, evServices = false,
                evProcs = false, evDns = false, evLogcat = false,
            ),
            p,
        )
        assertFalse(p.serviceWanted)
    }

    @Test
    fun from020WithWidgetsOnTheReadoutStaysOn() {
        val p = MonitorPrefs.fromJson(v020On)
        assertTrue(p.backgroundAccepted)
        assertEquals(1, p.consentVersion)
        assertTrue(p.consentCurrent)
        assertEquals(here, p.consentAt)
        assertEquals(0L, p.consentAcceptedMs)
        assertTrue(p.widgetsEnabled)
        assertTrue(p.readoutOn)
        assertFalse(p.statusOn)
        assertEquals(ReadoutLock.HIDE, p.readoutLock)
        assertEquals(listOf("bat", "mem", "clock", "screen", "bat_ma"), p.notifyMetrics)
        assertTrue(p.widgetsOn)
        assertTrue(p.serviceWanted)
        // Same install: nothing is cleared.
        assertEquals(p, p.forInstall(here))
        // The lock-screen choice "system" becomes "no values".
        assertEquals(ReadoutLock.NO_VALUES, MonitorPrefs.fromJson(v020(enabled = true, accepted = true, lockHide = false)).readoutLock)
    }

    @Test
    fun from020AcceptedWidgetsOff() {
        val p = MonitorPrefs.fromJson(v020(enabled = false, accepted = true))
        assertTrue(p.backgroundAccepted)
        assertEquals(1, p.consentVersion)
        assertFalse(p.widgetsEnabled)
        assertFalse(p.readoutOn)
        assertFalse(p.serviceWanted)
        assertEquals(10, p.widgetIntervalSec)
        assertTrue(p.widgetWakeLock)
    }

    @Test
    fun from020NotAcceptedNothingRuns() {
        // A debug state: switched on without the disclaimer.
        val p = MonitorPrefs.fromJson(v020(enabled = true, accepted = false))
        assertTrue(p.widgetsEnabled)
        assertFalse(p.backgroundAccepted)
        assertEquals(0, p.consentVersion)
        assertFalse(p.readoutOn)
        assertFalse(p.widgetsOn)
        assertFalse(p.serviceWanted)
        // Never accepted keeps the values and the old lock-screen choice.
        assertEquals(listOf("cpu", "bat"), p.notifyMetrics)
        assertEquals(10, p.widgetIntervalSec)
    }

    @Test
    fun migrationIsIdempotent() {
        listOf(v014, v020On, v020(true, true), v020(false, true), v020(true, false), v020(true, true, false), "{}").forEach { old ->
            val once = MonitorPrefs.fromJson(old)
            assertEquals(old, once, MonitorPrefs.fromJson(once.toJson()))
        }
    }

    @Test
    fun confIsRemovedFromThePageChoices() {
        val p = MonitorPrefs.fromJson("""{"consentVersion":0,"order":["conf","net"],"hidden":["conf"],"lastPage":"conf"}""")
        assertEquals(listOf("net"), p.order)
        assertEquals(emptySet<String>(), p.hidden)
        assertEquals("", p.lastPage)
        assertEquals("net", MonitorPrefs.fromJson("""{"lastPage":"net"}""").lastPage)
    }

    @Test
    fun unknownStoredValuesGiveDefaults() {
        val p = MonitorPrefs.fromJson(
            """{"consentVersion":-3,"readoutLock":"LOUD","statusLock":"hide","statusMetric":"","dismissedNotice":"x"}""",
        )
        assertEquals(ReadoutLock.HIDE, p.readoutLock)
        assertEquals(StatusLock.HIDE, p.statusLock)
        assertEquals("mem", p.statusMetric)
        assertEquals("", p.dismissedNotice)
        assertEquals(0, p.consentVersion)
        assertEquals(d, MonitorPrefs.fromJson("not json"))
        assertEquals(d, MonitorPrefs.fromJson(null))
        assertEquals(2, MonitorPrefs.fromJson("{\"widgetIntervalSec\":3}").widgetIntervalSec)
    }

    @Test
    fun newKeysWinOverOldOnes() {
        // Once consentVersion is stored, the old keys left in the file are ignored.
        val p = MonitorPrefs.fromJson(
            """{"consentVersion":1,"backgroundAccepted":false,"widgetsAccepted":true,"widgetLockHide":false,"widgetsEnabled":true}""",
        )
        assertFalse(p.backgroundAccepted)
        assertEquals(ReadoutLock.HIDE, p.readoutLock)
        assertFalse(p.readoutOn)
    }

    @Test
    fun derivedValues() {
        assertFalse(d.copy(widgetsEnabled = true).widgetsOn)
        assertTrue(d.copy(widgetsEnabled = true, backgroundAccepted = true).widgetsOn)
        assertFalse(d.copy(backgroundAccepted = true).serviceWanted)
        assertTrue(d.copy(backgroundAccepted = true, statusOn = true).serviceWanted)
        assertTrue(d.copy(backgroundAccepted = true, readoutOn = true).serviceWanted)
        // An old consent version keeps running features running, but a new switch-on needs consent.
        val old = d.copy(backgroundAccepted = true, consentVersion = 0, readoutOn = true)
        assertTrue(old.serviceWanted)
        assertFalse(old.consentCurrent)
    }

    @Test
    fun consentCountsOnlyOnTheInstallThatGaveIt() {
        // Restored to another phone, or reinstalled: all off, consent again. Values stay; lock modes go back to hide.
        val restored = all.forInstall(here + 1)
        assertFalse(restored.backgroundAccepted)
        assertEquals(0, restored.consentVersion)
        assertEquals(0L, restored.consentAt)
        assertEquals(0L, restored.consentAcceptedMs)
        assertFalse(restored.widgetsEnabled)
        assertFalse(restored.readoutOn)
        assertFalse(restored.statusOn)
        assertFalse(restored.serviceWanted)
        assertEquals(10, restored.widgetIntervalSec)
        assertEquals(listOf("cpu", "temp_max"), restored.notifyMetrics)
        assertEquals(ReadoutLock.HIDE, restored.readoutLock)
        assertEquals(StatusLock.HIDE, restored.statusLock)
        assertEquals("bat", restored.statusMetric)
        assertEquals(ReadoutLock.HIDE, all.copy(readoutLock = ReadoutLock.NO_VALUES).forInstall(here + 1).readoutLock)
        assertEquals(here + 1, restored.widgetMapAt)
        // Same install (also after an update): unchanged.
        assertEquals(all, all.forInstall(here))
        // A consent saved by 0.2.0 builds without the install time doesn't count either.
        assertFalse(MonitorPrefs.fromJson(v020On.replace("1796127603028,\"widgetMapAt\"", "0,\"widgetMapAt\"")).forInstall(here).backgroundAccepted)
        // A feature on without a consent (debug state) goes off on another install too.
        assertFalse(d.copy(statusOn = true).forInstall(here).statusOn)
        // Never accepted: no consent to clear; only the map's install is noted.
        assertEquals(d.copy(widgetMapAt = here), d.forInstall(here))
    }

    @Test
    fun lockModesGoBackToHideOnEveryOtherInstall() {
        val shown = d.copy(readoutLock = ReadoutLock.SHOW, statusLock = StatusLock.SHOW, widgetMapAt = here)
        // Same install, never accepted: the user's choice stays.
        assertEquals(shown, shown.forInstall(here))
        // Another install without any consent (restored settings, reinstall): hide again.
        val restored = shown.forInstall(here + 1)
        assertEquals(ReadoutLock.HIDE, restored.readoutLock)
        assertEquals(StatusLock.HIDE, restored.statusLock)
        assertEquals(shown.copy(readoutLock = ReadoutLock.HIDE, statusLock = StatusLock.HIDE, widgetMapAt = here + 1), restored)
        // Settings from before the install marker existed count as another install too.
        assertEquals(ReadoutLock.HIDE, shown.copy(widgetMapAt = 0).forInstall(here).readoutLock)
        // A consent from another install on the same map install (old 0.2.0 file): cleared, and hide.
        val oldConsent = all.copy(consentAt = 0, readoutLock = ReadoutLock.NO_VALUES)
        assertEquals(ReadoutLock.HIDE, oldConsent.forInstall(here).readoutLock)
        assertEquals(StatusLock.HIDE, oldConsent.forInstall(here).statusLock)
        // Once checked, the same install keeps a new choice.
        val chosen = restored.copy(statusLock = StatusLock.SHOW)
        assertEquals(chosen, chosen.forInstall(here + 1))
    }

    @Test
    fun widgetMapFromAnotherInstallIsStaleWithoutConsentToo() {
        // Widgets placed and set up on another install, never switched on: no consent, but a map.
        val restored = d.copy(widgetMapAt = here - 1)
        assertTrue(restored.widgetMapStale(here))
        // Settings from before the marker existed count as another install too.
        assertTrue(d.widgetMapStale(here))
        // Once checked, the map belongs here, also after app updates.
        val checked = restored.forInstall(here)
        assertFalse(checked.widgetMapStale(here))
        assertFalse(checked.widgetsOn)
        assertEquals(checked, MonitorPrefs.fromJson(checked.toJson()))
    }
}
