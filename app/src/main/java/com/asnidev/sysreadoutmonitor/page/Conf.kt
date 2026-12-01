package com.asnidev.sysreadoutmonitor.page

import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.ReadoutLock

/** An on/off line in srm.conf. */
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

/** What a tap on the conf page changes. */
sealed interface ConfAction {
    data object Interval : ConfAction
    data object TextSize : ConfAction
    data class TogglePage(val page: Page) : ConfAction
    data class MovePage(val page: Page, val delta: Int) : ConfAction
    data class Toggle(val setting: Setting) : ConfAction
    data class License(val name: String) : ConfAction
    /** Switch on usage and notification access through Shizuku's shell. */
    data object ShizukuGrants : ConfAction

    /** `[widgets] enabled`: the disclaimer first, then on and off. */
    data object Widgets : ConfAction
    data object WidgetInterval : ConfAction
    /** `wake_lock`: switching it on shows a battery warning first. */
    data object WidgetWakeLock : ConfAction
    /** The battery warning's answer: wake the phone each minute for the history. */
    data object WakeLockOn : ConfAction
    /** `lock_screen`: hide the readout on the lock screen, or show it without values. No dialog. */
    data object WidgetLockScreen : ConfAction
    data object CloseDialog : ConfAction
    /** Add or remove a value in the notification's summary line. */
    data class NotifyMetric(val id: String) : ConfAction
}

object Conf {
    /** Every page but conf in the user's order, hidden ones included (they keep their place). */
    fun order(p: MonitorPrefs): List<Page> = Page.arrange(p.order, emptySet()) - Page.CONF

    /** The settings after [action]; actions that aren't settings leave them as they are. */
    fun apply(p: MonitorPrefs, action: ConfAction): MonitorPrefs = when (action) {
        ConfAction.Interval -> {
            val all = MonitorPrefs.INTERVALS
            p.copy(intervalSec = all[(all.indexOf(p.intervalSec) + 1) % all.size])
        }
        ConfAction.TextSize -> p.copy(textSp = MonitorPrefs.DEFAULT_SP)
        is ConfAction.TogglePage -> if (action.page == Page.CONF) p else {
            val tab = action.page.tab
            p.copy(hidden = if (tab in p.hidden) p.hidden - tab else p.hidden + tab)
        }
        is ConfAction.MovePage -> {
            val list = order(p).toMutableList()
            val from = list.indexOf(action.page)
            val to = (from + action.delta).coerceIn(0, list.lastIndex)
            if (from < 0 || from == to) p else p.copy(order = list.apply { add(to, removeAt(from)) }.map { it.tab })
        }
        is ConfAction.Toggle -> action.setting.set(p, !action.setting.get(p))
        ConfAction.WidgetInterval -> {
            val all = MonitorPrefs.WIDGET_INTERVALS
            p.copy(widgetIntervalSec = all[(all.indexOf(p.widgetIntervalSec) + 1) % all.size])
        }
        ConfAction.WakeLockOn -> p.copy(widgetWakeLock = true)
        ConfAction.WidgetLockScreen -> p.copy(readoutLock = if (p.readoutLock == ReadoutLock.HIDE) ReadoutLock.NO_VALUES else ReadoutLock.HIDE)
        is ConfAction.NotifyMetric -> when {
            action.id in p.notifyMetrics -> p.copy(notifyMetrics = p.notifyMetrics - action.id)
            p.notifyMetrics.size >= MonitorPrefs.MAX_NOTIFY -> p
            else -> p.copy(notifyMetrics = p.notifyMetrics + action.id)
        }
        // Side effects (dialogs, the service) are the view model's; the settings stay as they are here.
        is ConfAction.License, ConfAction.ShizukuGrants, ConfAction.Widgets, ConfAction.WidgetWakeLock, ConfAction.CloseDialog -> p
    }
}
