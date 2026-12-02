package com.asnidev.sysreadoutmonitor.widget

import android.content.Context
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.asnidev.sysreadoutmonitor.SrmApp
import com.asnidev.sysreadoutmonitor.data.Consent
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.SwitchResult
import com.asnidev.sysreadoutmonitor.ui.settings.Route
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the background status card says (spec 6.7, Background activity). */
enum class ServiceStatus {
    /** No feature switched on (or no consent): nothing runs, and nothing should. */
    OFF,
    RUNNING,
    /** A feature is on with the consent, but the service does not run (force-stopped, or Android refused a start). */
    NOT_RUNNING,
}

/**
 * The one place that starts and stops the background service and changes the background
 * features. The settings screens, the debug extras and the app's start call it.
 *
 * Consent rule (security review L7): [accept] is the only call that stores the consent, and only
 * an explicit consent UI that shows the consent text ([com.asnidev.sysreadoutmonitor.ui.settings.ConsentText])
 * calls it, through [com.asnidev.sysreadoutmonitor.ui.settings.SettingsViewModel.accept]: the consent
 * screen's "Accept, switch on" and the widget configure screen's consent sheet "Accept and switch on"
 * (spec 3.6). Plus the `--es widgets on` debug extra, debug builds only.
 */
object Background {

    /** Measured cost; the same numbers as docs/MANUAL.md and docs/BRIEF.md. */
    const val BATTERY_COST =
        "Battery use: about 0.7 % of one CPU core with 3 widgets at 2 s, and about 0.3 % at 5 s. " +
            "Almost none with the screen off. Measured on an emulator. Your phone can differ."

    /** The wake-lock warning (the old conf dialog, in sentence case). */
    const val WAKE_LOCK_TEXT =
        "With wake lock on, an alarm wakes the phone from deep sleep about once a minute (Android may allow it " +
            "less often) and keeps it awake for one sample, at most 10 s. The history then has no gaps, but the " +
            "phone sleeps less and the battery lasts noticeably less. Use it for debugging or a full day's log. " +
            "Leave it off otherwise."

    // Pure rules, tested on the JVM.

    /** The screen a switch leads to: the consent screen when the consent is missing, else none. */
    fun routeFor(result: SwitchResult): Route? = when (result) {
        is SwitchResult.Applied -> null
        is SwitchResult.NeedsConsent -> Route.BACKGROUND_CONSENT
    }

    /** The status card from the settings and whether the service runs. */
    fun status(p: MonitorPrefs, running: Boolean): ServiceStatus = when {
        !p.serviceWanted -> ServiceStatus.OFF
        running -> ServiceStatus.RUNNING
        else -> ServiceStatus.NOT_RUNNING
    }

    /**
     * The notification permission must be asked for after [f] went on: only the two features
     * that exist as notifications (decision D4: widgets alone do not ask), only on Android 13
     * and newer, and only while notifications are off.
     */
    fun needsNotificationPermission(f: Feature, sdk: Int, notificationsEnabled: Boolean): Boolean =
        f != Feature.WIDGETS && sdk >= Build.VERSION_CODES.TIRAMISU && !notificationsEnabled

    /** The features that are on, in the order of the settings list. */
    fun featuresOn(p: MonitorPrefs): List<Feature> = buildList {
        if (p.widgetsEnabled) add(Feature.WIDGETS)
        if (p.statusOn) add(Feature.STATUS)
        if (p.readoutOn) add(Feature.READOUT)
    }

    fun title(f: Feature): String = when (f) {
        Feature.WIDGETS -> "Widgets"
        Feature.STATUS -> "Status-bar value"
        Feature.READOUT -> "Permanent readout"
    }

    /**
     * A swiped-away notification (spec 4.6): the status-bar value or the readout goes off and
     * settings say so once. The minimal service notification changes nothing (decision D3).
     */
    fun afterDismiss(p: MonitorPrefs, kind: NotifKind): MonitorPrefs = when (kind) {
        NotifKind.STATUS -> p.copy(statusOn = false, dismissedNotice = kind.tag)
        NotifKind.READOUT -> p.copy(readoutOn = false, dismissedNotice = kind.tag)
        NotifKind.SERVICE -> p
    }

    /** "Switch off" on a notification: that type off; on the minimal one (only widgets on), everything. */
    fun afterSwitchOff(p: MonitorPrefs, kind: NotifKind): MonitorPrefs = when (kind) {
        NotifKind.STATUS -> p.copy(statusOn = false)
        NotifKind.READOUT -> p.copy(readoutOn = false)
        NotifKind.SERVICE -> Consent.allOff(p)
    }

    /** The `dismissedNotice` value when notifications were blocked while a notification type was on. */
    const val NOTICE_BLOCKED = "blocked"

    /** How long a pending notification-permission dialog keeps the service from switching the types off. */
    const val ASK_GRACE_MS = 120_000L

    /**
     * Notifications are off for the app while the status-bar value or the readout is on: switch
     * them off (they exist only as notifications), unless Android's dialog was opened less than
     * [ASK_GRACE_MS] ago ([askAtMs], 0 for none) and its answer is still to come.
     */
    fun switchOffBlocked(enabled: Boolean, statusOn: Boolean, readoutOn: Boolean, askAtMs: Long, nowMs: Long): Boolean =
        !enabled && (statusOn || readoutOn) && (askAtMs == 0L || nowMs - askAtMs > ASK_GRACE_MS)

    fun offForBlocked(p: MonitorPrefs): MonitorPrefs = p.copy(statusOn = false, readoutOn = false, dismissedNotice = NOTICE_BLOCKED)

    /** When the app opened Android's notification-permission dialog (elapsedRealtime); 0 when no answer is pending. */
    @Volatile var notificationAskAt = 0L

    // Android side.

    fun dismissed(context: Context, kind: NotifKind) {
        if (kind == NotifKind.SERVICE) return
        SrmApp.of(context).updatePrefs { afterDismiss(it, kind) }
        sync(context)
    }

    fun switchOff(context: Context, kind: NotifKind) {
        SrmApp.of(context).updatePrefs { afterSwitchOff(it, kind) }
        sync(context)
    }

    fun needsNotificationPermission(context: Context, f: Feature): Boolean =
        needsNotificationPermission(f, Build.VERSION.SDK_INT, NotificationManagerCompat.from(context).areNotificationsEnabled())

    /**
     * Makes the service match the settings: on when a feature is on with the consent and it
     * does not run; off (the widgets then say they are off) when nothing needs it.
     */
    fun sync(context: Context) {
        val app = SrmApp.of(context)
        app.scope.launch {
            val p = app.loadedPrefs()
            when {
                p.serviceWanted -> if (WidgetService.instance == null) WidgetService.start(context)
                WidgetService.instance != null -> WidgetService.stop(context) // it draws "off" on its way out
                else -> Widgets.refresh(context)
            }
        }
    }

    /** "Start now" on the status card; false when Android does not allow it now. */
    fun startNow(context: Context): Boolean = WidgetService.start(context)

    /**
     * Switches [f]. Off always works. On works only with the current consent; otherwise nothing
     * changes and the result is [SwitchResult.NeedsConsent] (open [routeFor]).
     */
    fun setFeature(context: Context, f: Feature, on: Boolean): SwitchResult {
        val app = SrmApp.of(context)
        val result = Consent.switch(app.prefs.value ?: MonitorPrefs(), f, on)
        if (result is SwitchResult.Applied) {
            // Again on the newest settings: without the consent there, nothing switches on.
            app.updatePrefs { p -> (Consent.switch(p, f, on) as? SwitchResult.Applied)?.prefs ?: p }
            sync(context)
        }
        return result
    }

    /**
     * "Accept, switch on" of the consent screen or the configure screen's consent sheet: stores the consent for this install and switches
     * [f] on. With no feature (the screen opened on its own), only the consent is stored.
     */
    fun accept(context: Context, f: Feature?) {
        val app = SrmApp.of(context)
        val now = System.currentTimeMillis()
        app.updatePrefs { p ->
            val accepted = Consent.accept(p, f ?: Feature.WIDGETS, app.installedAt, now)
            if (f == null) accepted.copy(widgetsEnabled = p.widgetsEnabled) else accepted
        }
        sync(context)
    }

    /** All features off, the consent cleared, the service stopped. History and widget settings stay. */
    fun withdraw(context: Context) {
        SrmApp.of(context).updatePrefs(Consent::withdraw)
        sync(context)
    }

    /**
     * "Delete history". The request is marked first ([WidgetService.pendingClear]); whoever takes
     * it clears: the running service in its thread, the service's end instead of its last save,
     * the next service start, or here on IO when no service runs.
     */
    fun clearHistory(context: Context) {
        WidgetService.pendingClear.request()
        WidgetService.instance?.let {
            it.clearHistory()
            return
        }
        SrmApp.of(context).scope.launch {
            withContext(Dispatchers.IO) { if (WidgetService.pendingClear.take()) History(Widgets.historyDir(context)).clear() }
            Widgets.refresh(context)
        }
    }

    /** Bytes of history on the phone. Reads the disk: call it off the main thread. */
    fun historyBytes(context: Context): Long = History(Widgets.historyDir(context)).sizeOnDisk()
}
