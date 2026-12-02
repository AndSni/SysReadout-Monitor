package com.asnidev.sysreadoutmonitor.data

import org.json.JSONArray
import org.json.JSONObject

/** Everything the user can set in settings, plus the remembered page and text size. */
data class MonitorPrefs(
    /** Seconds between samples of the visible page; shell-based tables use at least [SHELL_MIN_SEC]. */
    val intervalSec: Int = 2,
    /** Tab names in display order; tabs missing here are appended in their default place. */
    val order: List<String> = emptyList(),
    /** Tab names the user switched off. */
    val hidden: Set<String> = emptySet(),
    val lastPage: String = "",
    /** Open on the last page seen instead of sys. */
    val rememberPage: Boolean = false,
    /** The "SYSTEM READOUT MONITOR" lines at the top of sys. */
    val banner: Boolean = true,
    val textSp: Float = DEFAULT_SP,
    val resolveHosts: Boolean = true,
    /** The optional local-VPN DNS monitor: real hostnames per app. */
    val dnsVpn: Boolean = false,
    val logcatWarnings: Boolean = false,
    val notifTitles: Boolean = false,
    // Journal sources.
    val evSystem: Boolean = true,
    val evApps: Boolean = true,
    val evServices: Boolean = true,
    val evScreen: Boolean = true,
    val evProcs: Boolean = true,
    val evConns: Boolean = true,
    val evDns: Boolean = true,
    val evNotif: Boolean = true,
    val evLogcat: Boolean = true,
    // Background features (live widgets, status-bar value, permanent readout): one consent for all.
    /** The user accepted the background consent (version [consentVersion]) on this install. */
    val backgroundAccepted: Boolean = false,
    /** The consent text version the user accepted; 0 is none. See [CONSENT_VERSION]. */
    val consentVersion: Int = 0,
    /** The app's first install time when the consent was given: a restore elsewhere has another. */
    val consentAt: Long = 0,
    /** Wall-clock time of the consent, for "accepted on"; 0 when not known (accepted by 0.2.0). */
    val consentAcceptedMs: Long = 0,
    /** Live widgets switched on. They run only with the consent ([widgetsOn]). */
    val widgetsEnabled: Boolean = false,
    /** Seconds between background samples while the screen is on. */
    val widgetIntervalSec: Int = 2,
    /** Wake the phone once a minute for a history sample while it sleeps. */
    val widgetWakeLock: Boolean = false,
    /** The permanent readout notification (type b). */
    val readoutOn: Boolean = false,
    /** Metric ids in the readout notification. */
    val notifyMetrics: List<String> = DEFAULT_NOTIFY,
    /** What the readout shows on the lock screen. */
    val readoutLock: ReadoutLock = ReadoutLock.HIDE,
    /** The status-bar value notification (type a). */
    val statusOn: Boolean = false,
    /** Metric id of the status-bar value. */
    val statusMetric: String = DEFAULT_STATUS,
    /** Draw the status-bar value inverted at the critical level. */
    val statusInvertCritical: Boolean = true,
    /** What the status-bar value shows on the lock screen. */
    val statusLock: StatusLock = StatusLock.HIDE,
    /** A notification the user swiped away (`status` or `readout`); settings tell once, then clear it. */
    val dismissedNotice: String = "",
    /** The app's first install time when the widget map was last checked: the install the map belongs to. */
    val widgetMapAt: Long = 0,
) {
    /** The consent is given and its text is the current one: switching a feature on needs no consent screen. */
    val consentCurrent: Boolean get() = backgroundAccepted && consentVersion >= CONSENT_VERSION

    /** At least one background feature is switched on. */
    val anyFeatureOn: Boolean get() = widgetsEnabled || readoutOn || statusOn

    /**
     * The background service may run: consent given and a feature on. An older consent version
     * keeps running features running until the user switches something (spec 5.3).
     */
    val serviceWanted: Boolean get() = backgroundAccepted && anyFeatureOn

    /** The widgets show live values: consent given and widgets switched on. */
    val widgetsOn: Boolean get() = backgroundAccepted && widgetsEnabled

    /**
     * These settings on the install that first installed at [installedAt]. A consent given on
     * another install (settings restored from a backup to a new phone, or after a reinstall) does
     * not count: all background features go off and the consent shows again, so nothing runs in
     * the background without consent on this phone. The values and the interval stay.
     *
     * The lock-screen modes go back to hide when the consent is cleared and on every settings
     * file from another install (the condition of [widgetMapStale]), with or without a consent:
     * the new phone shows no values on its lock screen until the user chooses so there.
     */
    fun forInstall(installedAt: Long): MonitorPrefs {
        val consentElsewhere = (backgroundAccepted || anyFeatureOn) && consentAt != installedAt
        val consent = if (consentElsewhere) {
            copy(
                backgroundAccepted = false, consentVersion = 0, consentAt = 0, consentAcceptedMs = 0,
                widgetsEnabled = false, readoutOn = false, statusOn = false,
            )
        } else {
            this
        }
        val locks = if (consentElsewhere || widgetMapStale(installedAt)) {
            consent.copy(readoutLock = ReadoutLock.HIDE, statusLock = StatusLock.HIDE)
        } else {
            consent
        }
        return locks.copy(widgetMapAt = installedAt)
    }

    /**
     * True when the stored widget map belongs to another install (a restore, a reinstall),
     * with or without a consent: its ids are another launcher's, so it is cleared.
     */
    fun widgetMapStale(installedAt: Long): Boolean = widgetMapAt != installedAt

    fun toJson(): String = JSONObject()
        .put("intervalSec", intervalSec)
        .put("order", JSONArray(order))
        .put("hidden", JSONArray(hidden.toList()))
        .put("lastPage", lastPage)
        .put("rememberPage", rememberPage)
        .put("banner", banner)
        .put("textSp", textSp.toDouble())
        .put("resolveHosts", resolveHosts).put("dnsVpn", dnsVpn)
        .put("logcatWarnings", logcatWarnings).put("notifTitles", notifTitles)
        .put("evSystem", evSystem).put("evApps", evApps).put("evServices", evServices).put("evScreen", evScreen)
        .put("evProcs", evProcs).put("evConns", evConns).put("evDns", evDns).put("evNotif", evNotif)
        .put("evLogcat", evLogcat)
        .put("backgroundAccepted", backgroundAccepted)
        .put("consentVersion", consentVersion)
        .put("widgetsConsentAt", consentAt)
        .put("consentAcceptedMs", consentAcceptedMs)
        .put("widgetsEnabled", widgetsEnabled)
        .put("widgetIntervalSec", widgetIntervalSec).put("widgetWakeLock", widgetWakeLock)
        .put("readoutOn", readoutOn)
        .put("notifyMetrics", JSONArray(notifyMetrics))
        .put("readoutLock", readoutLock.name)
        .put("statusOn", statusOn)
        .put("statusMetric", statusMetric)
        .put("statusInvertCritical", statusInvertCritical)
        .put("statusLock", statusLock.name)
        .put("dismissedNotice", dismissedNotice)
        .put("widgetMapAt", widgetMapAt)
        .toString()

    companion object {
        val INTERVALS = listOf(1, 2, 5, 10)
        const val SHELL_MIN_SEC = 5
        val WIDGET_INTERVALS = listOf(2, 5, 10, 30)
        val DEFAULT_NOTIFY = listOf("bat", "mem", "clock")
        const val MAX_NOTIFY = 6
        const val DEFAULT_SP = 12f
        const val MIN_SP = 8f
        const val MAX_SP = 20f
        const val DEFAULT_STATUS = "mem"
        /** The consent text version. A higher one shows the consent screen again at the next switch-on. */
        const val CONSENT_VERSION = 1
        /** The tab of the old terminal settings page; never stored as a page choice any more. */
        private const val OLD_SETTINGS_TAB = "conf"
        private val NOTICES = setOf("", "status", "readout")

        fun fromJson(s: String?): MonitorPrefs {
            val d = MonitorPrefs()
            val o = runCatching { JSONObject(s ?: return d) }.getOrElse { return d }
            fun strings(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) } }
            val base = MonitorPrefs(
                intervalSec = o.optInt("intervalSec", d.intervalSec).takeIf { it in INTERVALS } ?: d.intervalSec,
                order = strings("order")?.filter { it != OLD_SETTINGS_TAB } ?: d.order,
                hidden = strings("hidden")?.filter { it != OLD_SETTINGS_TAB }?.toSet() ?: d.hidden,
                lastPage = o.optString("lastPage", d.lastPage).takeIf { it != OLD_SETTINGS_TAB } ?: "",
                rememberPage = o.optBoolean("rememberPage", d.rememberPage),
                banner = o.optBoolean("banner", d.banner),
                textSp = o.optDouble("textSp", d.textSp.toDouble()).toFloat().coerceIn(MIN_SP, MAX_SP),
                resolveHosts = o.optBoolean("resolveHosts", d.resolveHosts),
                dnsVpn = o.optBoolean("dnsVpn", d.dnsVpn),
                logcatWarnings = o.optBoolean("logcatWarnings", d.logcatWarnings),
                notifTitles = o.optBoolean("notifTitles", d.notifTitles),
                evSystem = o.optBoolean("evSystem", d.evSystem),
                evApps = o.optBoolean("evApps", d.evApps),
                evServices = o.optBoolean("evServices", d.evServices),
                evScreen = o.optBoolean("evScreen", d.evScreen),
                evProcs = o.optBoolean("evProcs", d.evProcs),
                evConns = o.optBoolean("evConns", d.evConns),
                evDns = o.optBoolean("evDns", d.evDns),
                evNotif = o.optBoolean("evNotif", d.evNotif),
                evLogcat = o.optBoolean("evLogcat", d.evLogcat),
                consentAt = o.optLong("widgetsConsentAt", d.consentAt),
                widgetsEnabled = o.optBoolean("widgetsEnabled", d.widgetsEnabled),
                widgetIntervalSec = o.optInt("widgetIntervalSec", d.widgetIntervalSec).takeIf { it in WIDGET_INTERVALS } ?: d.widgetIntervalSec,
                widgetWakeLock = o.optBoolean("widgetWakeLock", d.widgetWakeLock),
                // Ids are checked against the metric list where they are used; unknown ones are skipped there.
                notifyMetrics = strings("notifyMetrics")?.distinct()?.take(MAX_NOTIFY) ?: d.notifyMetrics,
                widgetMapAt = o.optLong("widgetMapAt", d.widgetMapAt),
            )
            if (!o.has("consentVersion")) return migrate(base, o)
            return base.copy(
                backgroundAccepted = o.optBoolean("backgroundAccepted", d.backgroundAccepted),
                consentVersion = o.optInt("consentVersion", d.consentVersion).coerceAtLeast(0),
                consentAcceptedMs = o.optLong("consentAcceptedMs", d.consentAcceptedMs),
                readoutOn = o.optBoolean("readoutOn", d.readoutOn),
                readoutLock = enumOr(o.optString("readoutLock"), d.readoutLock),
                statusOn = o.optBoolean("statusOn", d.statusOn),
                statusMetric = o.optString("statusMetric", d.statusMetric).ifBlank { d.statusMetric },
                statusInvertCritical = o.optBoolean("statusInvertCritical", d.statusInvertCritical),
                statusLock = enumOr(o.optString("statusLock"), d.statusLock),
                dismissedNotice = o.optString("dismissedNotice", d.dismissedNotice).takeIf { it in NOTICES } ?: d.dismissedNotice,
            )
        }

        /**
         * A file from 0.1.x or 0.2.0 (no `consentVersion`). A 0.2.0 widget consent counts as
         * version 1, and its one notification becomes the readout: on while widgets are on, with
         * the old lock-screen choice (`widgetLockHide`: hide, else no values). 0.1.x has none of
         * these keys, so everything in the background stays off.
         */
        private fun migrate(base: MonitorPrefs, o: JSONObject): MonitorPrefs {
            val accepted = o.optBoolean("widgetsAccepted", false)
            return base.copy(
                backgroundAccepted = accepted,
                consentVersion = if (accepted) 1 else 0,
                consentAcceptedMs = 0,
                readoutOn = accepted && base.widgetsEnabled,
                readoutLock = if (o.optBoolean("widgetLockHide", true)) ReadoutLock.HIDE else ReadoutLock.NO_VALUES,
                statusOn = false,
            )
        }

        private inline fun <reified E : Enum<E>> enumOr(name: String, default: E): E =
            enumValues<E>().firstOrNull { it.name == name } ?: default
    }
}

/**
 * What the readout notification shows on the lock screen. [NO_VALUES] (name kept: it is stored)
 * is "Phone setting decides": private with a public version, so the values show when the phone
 * shows all notification content, and only the public text when it hides sensitive content.
 */
enum class ReadoutLock { HIDE, NO_VALUES, SHOW }

/** What the status-bar value shows on the lock screen. */
enum class StatusLock { HIDE, SHOW }
