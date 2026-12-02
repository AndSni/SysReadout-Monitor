package com.asnidev.sysreadoutmonitor.data

/** A background feature: each one runs the background service and needs the one consent. */
enum class Feature { WIDGETS, STATUS, READOUT }

/** What a switch did: the new settings, or the consent screen that must show first. */
sealed interface SwitchResult {
    data class Applied(val prefs: MonitorPrefs) : SwitchResult
    data class NeedsConsent(val feature: Feature) : SwitchResult
}

/** The consent rules for the background features (spec part D). Pure: the caller saves and starts the service. */
object Consent {

    /** Switching off always works. Switching on needs the current consent version. */
    fun switch(p: MonitorPrefs, f: Feature, on: Boolean): SwitchResult = when {
        !on -> SwitchResult.Applied(set(p, f, false))
        p.consentCurrent -> SwitchResult.Applied(set(p, f, true))
        else -> SwitchResult.NeedsConsent(f)
    }

    /** Every feature off, as [switch] off does for each; the consent stays (the notification's "switch off"). */
    fun allOff(p: MonitorPrefs): MonitorPrefs = Feature.entries.fold(p) { acc, f -> set(acc, f, false) }

    /** The user accepted the consent screen for [f] on the install of [installedAt], at wall-clock [nowMs]. */
    fun accept(p: MonitorPrefs, f: Feature, installedAt: Long, nowMs: Long): MonitorPrefs = set(
        p.copy(
            backgroundAccepted = true,
            consentVersion = MonitorPrefs.CONSENT_VERSION,
            consentAt = installedAt,
            consentAcceptedMs = nowMs,
        ),
        f, true,
    )

    /** All features off and the consent cleared. Values, lock modes, the interval and widget settings stay. */
    fun withdraw(p: MonitorPrefs): MonitorPrefs = p.copy(
        backgroundAccepted = false,
        consentVersion = 0,
        consentAt = 0,
        consentAcceptedMs = 0,
        widgetsEnabled = false,
        readoutOn = false,
        statusOn = false,
    )

    private fun set(p: MonitorPrefs, f: Feature, on: Boolean): MonitorPrefs = when (f) {
        Feature.WIDGETS -> p.copy(widgetsEnabled = on)
        Feature.STATUS -> p.copy(statusOn = on)
        Feature.READOUT -> p.copy(readoutOn = on)
    }
}
