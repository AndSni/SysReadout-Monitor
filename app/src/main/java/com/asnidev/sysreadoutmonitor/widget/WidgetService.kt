package com.asnidev.sysreadoutmonitor.widget

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.content.ContextCompat
import com.asnidev.sysreadoutmonitor.R
import com.asnidev.sysreadoutmonitor.SrmApp
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.ReadoutLock
import com.asnidev.sysreadoutmonitor.data.StatusLock
import com.asnidev.sysreadoutmonitor.page.Page
import com.asnidev.sysreadoutmonitor.ui.settings.Route
import com.asnidev.sysreadoutmonitor.ui.settings.SettingsActivity
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The live widgets, the status-bar value (type a) and the permanent readout (type b). Runs only
 * while the user has accepted the consent and a background feature is on
 * ([MonitorPrefs.serviceWanted]); it stops itself as soon as that is no longer true.
 *
 * Screen on: reads the metrics in use every `interval`, redraws the widgets and updates the
 * notifications. Screen off: no widget or readout redraws, one sample a minute (only while the
 * phone is awake; with `wake_lock` on, an alarm wakes it for that sample); the status-bar icon
 * changes then only when its digits change. Everything runs on one thread.
 *
 * Notifications (spec 4.2): one per type that is on, with the [Anchor] rule for the foreground one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WidgetService : Service() {

    private val app get() = SrmApp.of(this)
    private val serial = Dispatchers.Default.limitedParallelism(1)
    private val scope = CoroutineScope(
        SupervisorJob() + serial + CoroutineExceptionHandler { _, e -> Log.w(TAG, "widget service task failed", e) },
    )
    private val pokes = Channel<Unit>(Channel.CONFLATED)

    private lateinit var reader: MetricReader
    private lateinit var history: History
    private lateinit var renderer: WidgetRenderer
    private lateinit var power: PowerManager
    private var shizukuHeld = false
    private var savedAt = 0L
    @Volatile private var started = false

    // Notifications; all on the service's thread after onCreate.
    private val icons = StatusIconRenderer()
    /** The notifications that show now, and the foreground one among them. */
    private var posted: Set<NotifKind> = emptySet()
    private var anchor: NotifKind? = null
    /** What the readout shows (text, lock mode, tap target); null: not posted with values yet. */
    private var readoutKey: String? = null
    /** The status-bar value's setup and icon as last posted, and when ([StatusGate]). */
    private var statusSetup: String? = null
    private var statusIcon: String? = null
    private var statusAt = 0L

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            poke()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        power = getSystemService(PowerManager::class.java)
        Channels.ensure(this)
        // The anchor at once (within 5 s of the start): the one the settings ask for, with no
        // values yet. The first sample, a moment later, fills it in.
        val p = app.prefs.value ?: MonitorPrefs()
        val first = Anchor.anchor(p.statusOn, p.readoutOn, p.widgetsOn) ?: NotifKind.SERVICE
        if (!foreground(first, build(first, p, emptyMap()))) {
            Log.w(TAG, "startForeground refused; the widget service stops")
            stopSelf()
            return
        }
        // A notification of an earlier process (killed, for example by a permission change) outlives
        // it: start clean. The first sample posts again what is still wanted.
        (NotifKind.entries - first).forEach(::cancel)
        posted = setOf(first)
        anchor = first
        started = true
        instance = this
        _running.value = true
        reader = MetricReader(this)
        history = History(Widgets.historyDir(this))
        renderer = WidgetRenderer(this)
        ContextCompat.registerReceiver(
            this, screen,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch { run() }
        // A changed setting or widget takes effect at once, drawn in full.
        scope.launch {
            merge(app.prefs.drop(1), app.widgets.drop(1)).collect {
                renderer.forget()
                poke()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!started) return START_NOT_STICKY
        poke()
        return START_STICKY
    }

    override fun onDestroy() {
        if (started) {
            instance = null
            _running.value = false
            runCatching { unregisterReceiver(screen) }
            cancelAlarm()
        }
        scope.cancel()
        super.onDestroy()
    }

    /**
     * "Delete history" ([pendingClear] is set first): in the service's thread, so no sample writes
     * the old rings back; the graphs redraw empty. If the service stops first, run()'s end clears.
     */
    fun clearHistory() {
        scope.launch {
            if (!pendingClear.take()) return@launch
            history.clear()
            renderer.forget()
            poke()
        }
    }

    /** Draws everything again at the next sample, which comes now. */
    fun refresh() {
        scope.launch {
            renderer.forget()
            poke()
        }
    }

    fun poke() {
        pokes.trySend(Unit)
    }

    private suspend fun run() {
        // A delete that came while no service ran, or was lost while the last one stopped.
        if (pendingClear.take()) history.clear()
        try {
            while (scope.isActive) {
                val prefs = app.loadedPrefs()
                if (!prefs.serviceWanted) break
                sample(prefs)
                releaseTickLock()
                val screenOn = power.isInteractive
                if (!screenOn && prefs.widgetWakeLock) scheduleAlarm() else cancelAlarm()
                withTimeoutOrNull(if (screenOn) prefs.widgetIntervalSec * 1000L else SCREEN_OFF_MS) { pokes.receive() }
            }
        } finally {
            withContext(NonCancellable) {
                releaseTickLock()
                runCatching { history.saveOrClear(pendingClear) }
                reader.stop()
                holdShizuku(false)
                // The foreground one goes with the service; the others are ours to cancel.
                posted.forEach { k -> if (k != anchor) cancel(k) }
                posted = emptySet()
                // Off now: each widget says so and how to switch it on.
                val prefs = app.prefs.value
                if (prefs?.widgetsOn != true) {
                    val off = WidgetRenderer(this@WidgetService)
                    Widgets.placed(this@WidgetService, app.widgets.value.orEmpty()).forEach { off.message(it, Message.OFF) }
                }
                stopSelf()
            }
        }
    }

    private suspend fun sample(stored: MonitorPrefs) {
        var prefs = stored
        // Notifications blocked while a notification type is on: those types go off (they exist only
        // as notifications) and settings say why once; widgets keep running (spec 5.2, 6.7).
        val enabled = NotificationManagerCompat.from(this).areNotificationsEnabled()
        if (Background.switchOffBlocked(enabled, prefs.statusOn, prefs.readoutOn, Background.notificationAskAt, SystemClock.elapsedRealtime())) {
            app.updatePrefs(Background::offForBlocked)
            prefs = Background.offForBlocked(prefs)
            if (!prefs.serviceWanted) return
        }
        val placed = Widgets.placed(this, app.loadedWidgets())
        // Widgets off while another feature keeps the service: they read nothing and say they are off.
        val live = if (prefs.widgetsOn) placed else emptyList()
        val notify = if (prefs.readoutOn) Metric.of(prefs.notifyMetrics) else emptyList()
        val status = statusMetric(prefs)
        val used = (live.flatMap { Metric.of(it.prefs.metrics) } + notify + listOfNotNull(status)).toSet()
        // Screen off without wake_lock: no Shizuku (its helper process) until the screen is on again.
        holdShizuku(used.any { it.needsShizuku } && (power.isInteractive || prefs.widgetWakeLock))
        reader.watch(used)
        val values = reader.read(used)
        val epoch = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        history.record(epoch, elapsed, values)
        if (power.isInteractive) {
            val data = object : WidgetData {
                override fun value(m: Metric) = values[m]
                override fun series(m: Metric, windowMin: Int, points: Int) = Widgets.series(history, m, windowMin, points, epoch, elapsed)
            }
            if (prefs.widgetsOn) placed.forEach { renderer.render(it, data) } else placed.forEach { renderer.message(it, Message.OFF) }
        }
        notifications(prefs, values, enabled, elapsed)
        if (elapsed - savedAt >= SAVE_MS) {
            history.save()
            savedAt = elapsed
        }
    }

    /** The status-bar value's metric while that type is on; an old setting that no longer fits gives the default. */
    private fun statusMetric(p: MonitorPrefs): Metric? {
        if (!p.statusOn) return null
        return Metric.byId[p.statusMetric]?.takeIf(StatusIcon::eligible) ?: Metric.byId.getValue(MonitorPrefs.DEFAULT_STATUS)
    }

    /**
     * Posts what changed ([Anchor.plan] for the set of notifications, then the content rules):
     * the readout on a new text or lock mode, with the screen on; the status-bar value through
     * [StatusGate]; the minimal one only when the set changes.
     */
    private fun notifications(p: MonitorPrefs, values: Map<Metric, Double?>, enabled: Boolean, now: Long) {
        val wanted = Anchor.wanted(p.statusOn, p.readoutOn, p.widgetsOn)
        val newAnchor = Anchor.of(wanted) ?: return
        val plan = Anchor.plan(posted, anchor, wanted)
        fun forced(k: NotifKind) = k == plan.startForeground || k in plan.notify
        fun due(k: NotifKind): Boolean = when (k) {
            NotifKind.READOUT -> readoutKey(p, values).let { key -> key != readoutKey && (readoutKey == null || power.isInteractive) }
            NotifKind.STATUS -> statusDue(p, values, now)
            NotifKind.SERVICE -> false
        }
        if (forced(newAnchor) || due(newAnchor)) {
            // Android refused (should not happen while we run in the foreground): all stays as it was, the next sample tries again.
            if (!foreground(newAnchor, build(newAnchor, p, values, now))) return
        }
        (wanted - newAnchor).forEach { k ->
            if (enabled && (forced(k) || due(k))) post(k, build(k, p, values, now))
        }
        plan.cancel.forEach(::cancel)
        posted = wanted
        anchor = newAnchor
    }

    private fun readoutKey(p: MonitorPrefs, values: Map<Metric, Double?>): String {
        val metrics = Metric.of(p.notifyMetrics)
        val lines = NotifText.readout(metrics, values)
        return "${lines.title}|${lines.text}|${lines.bigLines}|${p.readoutLock}|${metrics.firstOrNull()?.page}"
    }

    private fun statusSetupKey(p: MonitorPrefs, m: Metric) = "${m.id}|${p.statusLock}|${p.statusInvertCritical}|${p.widgetIntervalSec}"

    private fun statusIconKey(p: MonitorPrefs, m: Metric, values: Map<Metric, Double?>): String {
        val v = values[m]
        return "${StatusIcon.iconText(m, v)}|${StatusIcon.inverted(m, v, p.statusInvertCritical)}"
    }

    private fun statusDue(p: MonitorPrefs, values: Map<Metric, Double?>, now: Long): Boolean {
        val m = statusMetric(p) ?: return false
        val minMs = maxOf(MIN_STATUS_MS, p.widgetIntervalSec * 1000L)
        return StatusGate.due(statusSetup, statusSetupKey(p, m), statusIcon, statusIconKey(p, m, values), statusAt, now, minMs)
    }

    /**
     * The notification of [kind] with [values]. [now] (elapsedRealtime) records what was built,
     * for the change rules; null (the placeholder in onCreate) records nothing.
     */
    private fun build(kind: NotifKind, p: MonitorPrefs, values: Map<Metric, Double?>, now: Long? = null): Notification {
        val b = NotificationCompat.Builder(this, kind.channel)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            // Android 14 and newer: a swipe removes it; the type then goes off (spec 4.6, D3 for SERVICE).
            .setDeleteIntent(NotifActions.pendingIntent(this, NotifActions.ACTION_DISMISSED, kind))
        val page: Page
        val route: Route
        when (kind) {
            NotifKind.STATUS -> {
                val m = statusMetric(p) ?: Metric.byId.getValue(MonitorPrefs.DEFAULT_STATUS)
                val v = values[m]
                val text = StatusIcon.iconText(m, v) ?: Metric.NONE
                val inverted = StatusIcon.inverted(m, v, p.statusInvertCritical)
                b.setSmallIcon(IconCompat.createWithBitmap(icons.draw(text, inverted)))
                    .setContentTitle(NotifText.statusTitle(m, v))
                    .setContentText(NotifText.statusText(p.widgetIntervalSec))
                    // The number is in the icon: hiding the notification is the only way to keep it private.
                    .setVisibility(if (p.statusLock == StatusLock.SHOW) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_SECRET)
                page = m.page
                route = Route.NOTIFICATIONS
                if (now != null) {
                    statusSetup = statusSetupKey(p, m)
                    statusIcon = statusIconKey(p, m, values)
                    statusAt = now
                }
            }
            NotifKind.READOUT -> {
                val metrics = Metric.of(p.notifyMetrics)
                val lines = NotifText.readout(metrics, values)
                b.setSmallIcon(R.drawable.ic_stat_srm)
                    .setContentTitle(lines.title)
                    .setContentText(lines.text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(lines.bigLines.joinToString("\n")))
                when (p.readoutLock) {
                    // Nothing on the lock screen.
                    ReadoutLock.HIDE -> b.setVisibility(NotificationCompat.VISIBILITY_SECRET)
                    // The phone decides; the public version shows no values.
                    ReadoutLock.NO_VALUES -> b.setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(publicReadout())
                    ReadoutLock.SHOW -> b.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                }
                page = metrics.firstOrNull()?.page ?: Page.SYS
                route = Route.NOTIFICATIONS
                if (now != null) readoutKey = readoutKey(p, values)
            }
            NotifKind.SERVICE -> {
                b.setSmallIcon(R.drawable.ic_stat_srm)
                    .setContentText(NotifText.SERVICE)
                    .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                page = Page.SYS
                route = Route.WIDGETS
            }
        }
        return b.setContentIntent(Widgets.open(this, kind.id, page))
            .addAction(0, "Settings", SettingsActivity.pendingIntent(this, kind.id, route))
            .addAction(0, "Switch off", NotifActions.pendingIntent(this, NotifActions.ACTION_SWITCH_OFF, kind))
            .build()
    }

    private fun publicReadout(): Notification = NotificationCompat.Builder(this, Channels.READOUT)
        .setSmallIcon(R.drawable.ic_stat_srm)
        .setContentText(NotifText.READOUT_PUBLIC)
        .setShowWhen(false)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .build()

    /** A notification that is not the foreground one. Only called while notifications are allowed. */
    @SuppressLint("MissingPermission")
    private fun post(kind: NotifKind, n: Notification) {
        runCatching { NotificationManagerCompat.from(this).notify(kind.id, n) }.onFailure { Log.w(TAG, "notify $kind failed", it) }
    }

    private fun cancel(kind: NotifKind) {
        runCatching { NotificationManagerCompat.from(this).cancel(kind.id) }
    }

    /** Shizuku runs for the service only while a widget or the notification shows a Shizuku metric. */
    private fun holdShizuku(need: Boolean) {
        if (need == shizukuHeld) return
        shizukuHeld = need
        if (need) {
            reader.shizuku = app.acquireShizuku()
        } else {
            reader.shizuku = null
            app.releaseShizuku()
        }
    }

    /** [n] as the foreground notification with id [kind] (the first time, the start of the foreground state); false when Android refuses. */
    private fun foreground(kind: NotifKind, n: Notification): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, kind.id, n, type)
        true
    } catch (e: RuntimeException) {
        // ForegroundServiceStartNotAllowedException (a start from the background), or a missing permission.
        Log.w(TAG, "can't run in the foreground", e)
        false
    }

    private fun alarmIntent(): PendingIntent = PendingIntent.getBroadcast(
        this, 0, Intent(this, BootReceiver::class.java).setAction(BootReceiver.ACTION_TICK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * `wake_lock` on and the screen off: wake the phone in a minute for one sample. No exact-alarm
     * permission is asked for: exact only where Android allows it (checked, and the SecurityException
     * caught), else inexact, which lint can't follow.
     */
    @SuppressLint("MissingPermission")
    private fun scheduleAlarm() {
        val am = getSystemService(AlarmManager::class.java)
        val at = SystemClock.elapsedRealtime() + SCREEN_OFF_MS
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, alarmIntent())
            } else {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, alarmIntent())
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, alarmIntent())
        }
    }

    private fun cancelAlarm() {
        runCatching { getSystemService(AlarmManager::class.java).cancel(alarmIntent()) }
    }

    companion object {
        private const val TAG = "SRM"
        /** The status-bar icon changes at most this often, whatever the interval (spec 4.4). */
        private const val MIN_STATUS_MS = 2_000L
        private const val SCREEN_OFF_MS = 60_000L
        private const val SAVE_MS = 5 * 60_000L
        /** The longest a wake-lock tick may keep the phone awake. */
        const val TICK_LOCK_MS = 10_000L

        /** "Delete history" waiting for the service's thread; see [Background.clearHistory]. */
        val pendingClear = PendingClear()

        private val _running = MutableStateFlow(false)

        /** The service runs in this process (from onCreate to onDestroy). The background status card shows it. */
        val running: StateFlow<Boolean> = _running

        /** The running service, if any (same process). */
        @Volatile var instance: WidgetService? = null
            private set

        private var tickLock: PowerManager.WakeLock? = null

        /** Starts the service; false when Android doesn't allow it now (e.g. from the background). */
        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, WidgetService::class.java))
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "can't start the widget service", e)
            false
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WidgetService::class.java))
        }

        /** The wake-lock alarm: holds the phone awake (10 s at most) until the next sample is done. */
        @Synchronized
        fun tick(context: Context) {
            val service = instance ?: return
            if (tickLock?.isHeld != true) {
                tickLock = context.getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SRMonitor:widget-sample")
                    .apply {
                        setReferenceCounted(false)
                        acquire(TICK_LOCK_MS)
                    }
            }
            service.poke()
        }

        @Synchronized
        private fun releaseTickLock() {
            tickLock?.let { if (it.isHeld) it.release() }
            tickLock = null
        }
    }
}
