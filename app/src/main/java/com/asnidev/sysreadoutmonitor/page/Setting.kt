package com.asnidev.sysreadoutmonitor.page

import com.asnidev.sysreadoutmonitor.data.MonitorPrefs

/** An on/off setting, with its stable key for "Copy settings as text" (the old srm.conf names). */
enum class Setting(val key: String, val get: (MonitorPrefs) -> Boolean, val set: (MonitorPrefs, Boolean) -> MonitorPrefs) {
    BANNER("banner", { it.banner }, { p, v -> p.copy(banner = v) }),
    REMEMBER_PAGE("remember_page", { it.rememberPage }, { p, v -> p.copy(rememberPage = v) }),
    REVERSE_DNS("reverse_dns", { it.resolveHosts }, { p, v -> p.copy(resolveHosts = v) }),
    SYSTEM("system", { it.evSystem }, { p, v -> p.copy(evSystem = v) }),
    APPS("app_switches", { it.evApps }, { p, v -> p.copy(evApps = v) }),
    SERVICES("services", { it.evServices }, { p, v -> p.copy(evServices = v) }),
    SCREEN("screen_lock", { it.evScreen }, { p, v -> p.copy(evScreen = v) }),
    PROCS("processes", { it.evProcs }, { p, v -> p.copy(evProcs = v) }),
    CONNS("connections", { it.evConns }, { p, v -> p.copy(evConns = v) }),
    DNS("dns", { it.evDns }, { p, v -> p.copy(evDns = v) }),
    NOTIFICATIONS("notifications", { it.evNotif }, { p, v -> p.copy(evNotif = v) }),
    NOTIF_TITLES("notif_titles", { it.notifTitles }, { p, v -> p.copy(notifTitles = v) }),
    LOGCAT("logcat", { it.evLogcat }, { p, v -> p.copy(evLogcat = v) }),
    LOGCAT_WARNINGS("logcat_warnings", { it.logcatWarnings }, { p, v -> p.copy(logcatWarnings = v) }),
}
