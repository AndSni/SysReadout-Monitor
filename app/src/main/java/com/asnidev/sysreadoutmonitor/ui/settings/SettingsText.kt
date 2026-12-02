package com.asnidev.sysreadoutmonitor.ui.settings

import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.ReadoutLock
import com.asnidev.sysreadoutmonitor.page.PageOrder
import com.asnidev.sysreadoutmonitor.page.Setting
import com.asnidev.sysreadoutmonitor.widget.WidgetPrefs
import java.util.Locale

/**
 * "Copy settings as text" in About: the settings as `srm.conf`-style `key = value` lines, for
 * bug reports. Pure. The keys are stable (the conf page's names where it had one). Internal
 * values are left out: install and consent times, the last page, notices, the widget map marker.
 */
object SettingsText {

    fun confText(prefs: MonitorPrefs, widgets: Map<Int, WidgetPrefs>, version: String): String {
        val out = StringBuilder()
        fun section(name: String) {
            if (out.isNotEmpty()) out.append('\n')
            out.append('[').append(name).append("]\n")
        }
        fun set(key: String, value: String) {
            out.append(key.padEnd(KEY_WIDTH)).append("= ").append(value).append('\n')
        }
        fun flag(on: Boolean) = if (on) "on" else "off"
        fun toggle(s: Setting) = set(s.key, flag(s.get(prefs)))

        out.append("# srm.conf · SR Monitor ").append(version).append('\n')

        section("display")
        set("refresh", "${prefs.intervalSec}s")
        set("text_size", sp(prefs.textSp))
        toggle(Setting.BANNER)
        toggle(Setting.REMEMBER_PAGE)
        set("pages", PageOrder.order(prefs).joinToString(", ") { it.tab })
        set("hidden", PageOrder.order(prefs).filter { it !in PageOrder.shown(prefs) }.joinToString(", ") { it.tab }.ifEmpty { "none" })

        section("dns")
        set("dns_monitor", flag(prefs.dnsVpn))
        toggle(Setting.REVERSE_DNS)

        section("journal")
        listOf(
            Setting.SYSTEM, Setting.APPS, Setting.SERVICES, Setting.SCREEN, Setting.PROCS, Setting.CONNS,
            Setting.DNS, Setting.NOTIFICATIONS, Setting.NOTIF_TITLES, Setting.LOGCAT, Setting.LOGCAT_WARNINGS,
        ).forEach(::toggle)

        section("background")
        set(
            "consent",
            when {
                prefs.consentCurrent -> "accepted (version ${prefs.consentVersion})"
                prefs.backgroundAccepted -> "accepted (old version ${prefs.consentVersion})"
                else -> "not given"
            },
        )
        set("widgets", flag(prefs.widgetsEnabled))
        set("interval", "${prefs.widgetIntervalSec}s")
        set("wake_lock", flag(prefs.widgetWakeLock))

        section("notifications")
        set("status_value", flag(prefs.statusOn))
        set("status_metric", prefs.statusMetric)
        set("status_invert_critical", flag(prefs.statusInvertCritical))
        set("status_lock_screen", prefs.statusLock.name.lowercase(Locale.ROOT))
        set("readout", flag(prefs.readoutOn))
        set("readout_values", prefs.notifyMetrics.joinToString(", ").ifEmpty { "none" })
        set("readout_lock_screen", readoutLock(prefs.readoutLock))

        if (widgets.isEmpty()) {
            section("widgets")
            set("placed", "none")
        }
        widgets.toSortedMap().forEach { (id, w) ->
            section("widget $id")
            set("kind", w.kind.id)
            set("values", w.metrics.joinToString(", "))
            set("background", WidgetPrefs.hex(w.background))
            set("transparency", "${w.transparency}%")
            set("text", WidgetPrefs.hex(w.text))
            set("accent", WidgetPrefs.hex(w.accent))
            set("colour_by_state", flag(w.byState))
            set("window", "${w.windowMin} min")
            set("labels", flag(w.labels))
        }
        return out.toString()
    }

    /** The same three modes as the settings screen: "Phone setting decides" is not "no values". */
    private fun readoutLock(l: ReadoutLock): String = when (l) {
        ReadoutLock.HIDE -> "hide"
        ReadoutLock.NO_VALUES -> "phone_setting"
        ReadoutLock.SHOW -> "show"
    }

    private fun sp(v: Float) = String.format(Locale.US, "%.1fsp", v).replace(".0sp", "sp")

    private const val KEY_WIDTH = 24
}
