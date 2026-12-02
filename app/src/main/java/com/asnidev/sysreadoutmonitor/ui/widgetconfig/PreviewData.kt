package com.asnidev.sysreadoutmonitor.ui.widgetconfig

import android.content.Context
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.asnidev.sysreadoutmonitor.monitor.ShizukuBridge
import com.asnidev.sysreadoutmonitor.widget.History
import com.asnidev.sysreadoutmonitor.widget.Metric
import com.asnidev.sysreadoutmonitor.widget.Placed
import com.asnidev.sysreadoutmonitor.widget.MetricReader
import com.asnidev.sysreadoutmonitor.widget.SizeDp
import com.asnidev.sysreadoutmonitor.widget.WidgetData
import com.asnidev.sysreadoutmonitor.widget.WidgetRenderer
import com.asnidev.sysreadoutmonitor.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the preview draws: the widget with the settings on screen, at [size]. */
data class PreviewInput(val widget: Placed, val size: SizeDp)

/** One drawn preview: the views to apply, and the values they show (null = `--`). */
class PreviewFrame(val views: RemoteViews?, val values: Map<Metric, Double?>, val samples: Int)

/**
 * The live data of the configure screen's preview (spec 3.2). Not background work: it runs only
 * while the activity is STARTED ([attach] uses `repeatOnLifecycle`) and stops with it.
 *
 * - Its own [MetricReader], and a local [History] that reads the service's rings from disk once
 *   and then adds its own 1 s samples in memory. It never calls [History.save], so the service's
 *   files never change here.
 * - Everything (reading, history, drawing) runs on one serial dispatcher, so the reader and the
 *   history (both not thread-safe) see one thread at a time. Only the finished [RemoteViews] go
 *   to the main thread.
 * - Shizuku: [shizuku] is the bridge the activity holds while a Shizuku value is selected; null
 *   otherwise, and then the reader makes no Shizuku call.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PreviewData(context: Context) {

    private val app = context.applicationContext
    private val serial = Dispatchers.IO.limitedParallelism(1)
    // Created on first use on the serial thread: the history reads files.
    private var reader: MetricReader? = null
    private var history: History? = null
    /** Drawn with the activity's context, so the density and the theme are the screen's. */
    private val renderer = WidgetRenderer(context)

    private val input = MutableStateFlow<PreviewInput?>(null)
    private val _frame = MutableStateFlow<PreviewFrame?>(null)

    /** The newest preview; null until the first one is drawn (the screen shows "loading"). */
    val frame: StateFlow<PreviewFrame?> = _frame

    /** The bridge while a Shizuku value is selected, else null. Set from the main thread. */
    @Volatile var shizuku: ShizukuBridge? = null

    // Owned by the serial thread.
    private var values: Map<Metric, Double?> = emptyMap()
    private var samples = 0

    /** What to draw now; a change draws at once with the last values (no extra read). */
    fun show(widget: Placed, size: SizeDp) {
        input.value = PreviewInput(widget, size)
    }

    /** Runs the preview while [owner] is STARTED. Call once, from onCreate. */
    fun attach(owner: LifecycleOwner) {
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                withContext(serial) {
                    // A changed setting redraws now, between two samples (after the first one:
                    // before it, the screen shows "loading", not a widget full of --).
                    launch { input.filterNotNull().collect { if (samples > 0) draw(it) } }
                    try {
                        input.filterNotNull().first()
                        while (true) {
                            val start = SystemClock.elapsedRealtime()
                            input.value?.let { sample(it) }
                            delay((TICK_MS - (SystemClock.elapsedRealtime() - start)).coerceAtLeast(MIN_PAUSE_MS))
                        }
                    } finally {
                        // Stopped: no sensor listener stays registered.
                        reader?.stop()
                    }
                }
            }
        }
    }

    private suspend fun sample(i: PreviewInput) {
        val r = reader ?: MetricReader(app).also { reader = it }
        val h = history ?: History(Widgets.historyDir(app)).also { history = it }
        val used = Metric.of(i.widget.prefs.metrics).toSet()
        r.shizuku = shizuku
        r.watch(used)
        val read = r.read(used)
        h.record(System.currentTimeMillis(), SystemClock.elapsedRealtime(), read)
        values = read
        samples++
        draw(input.value ?: i)
    }

    private fun draw(i: PreviewInput) {
        val h = history ?: History(Widgets.historyDir(app)).also { history = it }
        val now = values
        val epoch = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val data = object : WidgetData {
            override fun value(m: Metric) = now[m]
            override fun series(m: Metric, windowMin: Int, points: Int) = Widgets.series(h, m, windowMin, points, epoch, elapsed)
        }
        // No tap targets: the preview must never open anything. A failure gives null (logged in build).
        val views = renderer.build(i.widget, data, i.size, taps = false)
        _frame.value = PreviewFrame(views, now, samples)
    }

    private companion object {
        /** One sample a second (spec 3.2). */
        const val TICK_MS = 1_000L
        const val MIN_PAUSE_MS = 200L
    }
}
