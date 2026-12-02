package com.asnidev.sysreadoutmonitor.widget

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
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
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.asnidev.sysreadoutmonitor.R
import com.asnidev.sysreadoutmonitor.SrmApp
import com.asnidev.sysreadoutmonitor.data.Consent
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.data.ReadoutLock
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
 * The live widgets and the readout notification. Runs only while the user has accepted the
 * consent and a background feature is on ([MonitorPrefs.serviceWanted]); it stops itself as
 * soon as that is no longer true.
 *
 * Screen on: reads the metrics in use every `interval` and redraws the widgets. Screen off:
 * no redraws, one history sample a minute (only while the phone is awake; with `wake_lock`
 * on, an alarm wakes it for that sample). Everything runs on one thread.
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
    private var summary: String? = null
    /** A tap on the notification opens the page of the first readout value (sys without one). */
    private var tapPage = Page.SYS
    /** Lock-screen setting of the shown notification; hidden until the settings are read. */
    private var lock = ReadoutLock.HIDE
    @Volatile private var started = false

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            poke()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        power = getSystemService(PowerManager::class.java)
        channel()
        if (!foreground(getString(R.string.widget_placeholder))) {
            Log.w(TAG, "startForeground refused; the widget service stops")
            stopSelf()
            return
        }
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
        when (intent?.action) {
            ACTION_STOP -> app.updatePrefs(Consent::allOff) // run() sees it and stops; the consent stays
            else -> poke()
        }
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

    private suspend fun sample(prefs: MonitorPrefs) {
        val placed = Widgets.placed(this, app.loadedWidgets())
        // Widgets off while another feature keeps the service: they read nothing and say they are off.
        val live = if (prefs.widgetsOn) placed else emptyList()
        val notify = if (prefs.readoutOn) Metric.of(prefs.notifyMetrics) else emptyList()
        val page = notify.firstOrNull()?.page ?: Page.SYS
        val lockChanged = prefs.readoutLock != lock || page != tapPage
        tapPage = page
        val used = (live.flatMap { Metric.of(it.prefs.metrics) } + notify).toSet()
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
            val text = notify.joinToString(" · ") { "${it.label} ${it.format(values[it])}" }.ifEmpty { WIDGETS_TEXT }
            if (text != summary || lockChanged) {
                val before = lock
                lock = prefs.readoutLock
                if (foreground(text)) summary = text else lock = before
            }
        }
        if (elapsed - savedAt >= SAVE_MS) {
            history.save()
            savedAt = elapsed
        }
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

    private fun channel() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CHANNEL, getString(R.string.widget_channel), NotificationManager.IMPORTANCE_LOW).apply {
            description = getString(R.string.widget_channel_desc)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun notification(text: String): Notification {
        // On the lock screen: only that widgets are on, never the values.
        val public = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_srm)
            .setContentText(PUBLIC_TEXT)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        val stop = PendingIntent.getService(
            this, 0, Intent(this, WidgetService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_srm)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .apply {
                when (lock) {
                    // Nothing on the lock screen.
                    ReadoutLock.HIDE -> setVisibility(NotificationCompat.VISIBILITY_SECRET)
                    // The phone decides; the public version shows no values.
                    ReadoutLock.NO_VALUES -> setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(public)
                    ReadoutLock.SHOW -> setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                }
            }
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(Widgets.open(this, NOTIFICATION_ID, tapPage))
            .addAction(0, "Settings", SettingsActivity.pendingIntent(this, NOTIFICATION_ID, Route.NOTIFICATIONS))
            .addAction(0, "Switch off", stop)
            .build()
    }

    /** Shows [text] in the notification (starting the foreground state the first time); false when Android refuses. */
    private fun foreground(text: String): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(text), type)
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
        /** The notification channel; settings open its Android settings page. */
        const val CHANNEL = "widgets"
        private const val PUBLIC_TEXT = "live widgets on"
        /** The text while the readout is off (only widgets run). */
        private const val WIDGETS_TEXT = "SR Monitor live widgets are on"
        private const val NOTIFICATION_ID = 0x5244
        const val ACTION_STOP = "com.asnidev.sysreadoutmonitor.widget.STOP"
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
