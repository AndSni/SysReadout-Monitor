package com.asnidev.sysreadoutmonitor.data

import org.json.JSONArray
import org.json.JSONObject

/** Everything the user can set on the conf page, plus the remembered page and text size. */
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
    // Live widgets: off until the user accepts the disclaimer and switches them on.
    val widgetsEnabled: Boolean = false,
    /** The user accepted the widget disclaimer once. */
    val widgetsAccepted: Boolean = false,
    /** Seconds between widget samples while the screen is on. */
    val widgetIntervalSec: Int = 2,
    /** Wake the phone once a minute for a history sample while it sleeps. */
    val widgetWakeLock: Boolean = false,
    /** `lock_screen`: hide the notification on the lock screen (default), or let the system decide. */
    val widgetLockHide: Boolean = true,
    /** Metric ids in the notification's summary line. */
    val notifyMetrics: List<String> = DEFAULT_NOTIFY,
    /** The app's first install time when the disclaimer was accepted: a restore elsewhere has another. */
    val widgetsConsentAt: Long = 0,
    /** The app's first install time when the widget map was last checked: the install the map belongs to. */
    val widgetMapAt: Long = 0,
) {
    /** Widgets and their service may run: accepted and switched on. */
    val widgetsOn: Boolean get() = widgetsEnabled && widgetsAccepted

    /**
     * These settings on the install that first installed at [installedAt]. A consent given on
     * another install (settings restored from a backup to a new phone, or after a reinstall) does
     * not count: widgets go off and the disclaimer shows again, so nothing runs in the
     * background without consent on this phone.
     */
    fun forInstall(installedAt: Long): MonitorPrefs {
        val consent = if ((widgetsAccepted || widgetsEnabled) && widgetsConsentAt != installedAt) {
            copy(widgetsEnabled = false, widgetsAccepted = false, widgetsConsentAt = 0)
        } else {
            this
        }
        return consent.copy(widgetMapAt = installedAt)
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
        .put("widgetsEnabled", widgetsEnabled).put("widgetsAccepted", widgetsAccepted)
        .put("widgetIntervalSec", widgetIntervalSec).put("widgetWakeLock", widgetWakeLock)
        .put("widgetLockHide", widgetLockHide)
        .put("notifyMetrics", JSONArray(notifyMetrics))
        .put("widgetsConsentAt", widgetsConsentAt)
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

        fun fromJson(s: String?): MonitorPrefs {
            val d = MonitorPrefs()
            val o = runCatching { JSONObject(s ?: return d) }.getOrElse { return d }
            fun strings(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) } }
            return MonitorPrefs(
                intervalSec = o.optInt("intervalSec", d.intervalSec).takeIf { it in INTERVALS } ?: d.intervalSec,
                order = strings("order") ?: d.order,
                hidden = strings("hidden")?.toSet() ?: d.hidden,
                lastPage = o.optString("lastPage", d.lastPage),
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
                widgetsEnabled = o.optBoolean("widgetsEnabled", d.widgetsEnabled),
                widgetsAccepted = o.optBoolean("widgetsAccepted", d.widgetsAccepted),
                widgetIntervalSec = o.optInt("widgetIntervalSec", d.widgetIntervalSec).takeIf { it in WIDGET_INTERVALS } ?: d.widgetIntervalSec,
                widgetWakeLock = o.optBoolean("widgetWakeLock", d.widgetWakeLock),
                widgetLockHide = o.optBoolean("widgetLockHide", d.widgetLockHide),
                // Ids are checked against the metric list where they are used; unknown ones are skipped there.
                notifyMetrics = strings("notifyMetrics")?.distinct()?.take(MAX_NOTIFY) ?: d.notifyMetrics,
                widgetsConsentAt = o.optLong("widgetsConsentAt", d.widgetsConsentAt),
                widgetMapAt = o.optLong("widgetMapAt", d.widgetMapAt),
            )
        }
    }
}
