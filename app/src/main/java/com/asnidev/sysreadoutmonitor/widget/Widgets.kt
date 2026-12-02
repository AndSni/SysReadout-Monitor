package com.asnidev.sysreadoutmonitor.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.asnidev.sysreadoutmonitor.MainActivity
import com.asnidev.sysreadoutmonitor.R
import com.asnidev.sysreadoutmonitor.SrmApp
import com.asnidev.sysreadoutmonitor.data.Feature
import com.asnidev.sysreadoutmonitor.page.Page
import com.asnidev.sysreadoutmonitor.ui.settings.Route
import com.asnidev.sysreadoutmonitor.ui.settings.SettingsActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * What the three widget providers share. Updates come from [WidgetService] while widgets
 * are on; the system's own update calls (placing, resizing, a launcher restart) only ask
 * for a redraw. [AppWidgetProvider] calls run on the main thread, so the work goes to the
 * app's scope while the broadcast stays open ([goAsync]).
 */
abstract class SrmWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // The receiver is exported: only ids that really are this provider's widgets lead to any
        // work. One binder call for our ids, whatever the size of the array that came in.
        val ours = ours(context, manager)
        if (ids.none { it in ours }) return
        async(context) { Widgets.refresh(context) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle?) {
        if (id !in ours(context, manager)) return
        async(context) { Widgets.refresh(context) }
    }

    private fun ours(context: Context, manager: AppWidgetManager): Set<Int> =
        runCatching { manager.getAppWidgetIds(ComponentName(context, javaClass)).toHashSet() }.getOrDefault(emptySet())

    override fun onDeleted(context: Context, ids: IntArray) = async(context) {
        val app = SrmApp.of(context)
        app.loadedWidgets()
        app.updateWidgets { it - ids.toSet() }
    }

    private fun async(context: Context, block: suspend () -> Unit) {
        val pending = goAsync()
        SrmApp.of(context).scope.launch {
            try {
                withTimeoutOrNull(BROADCAST_MS) { block() }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        /** A broadcast may take 10 s; stay well under it. */
        const val BROADCAST_MS = 8_000L
    }
}

class DigitsWidget : SrmWidget()
class GaugeWidget : SrmWidget()
class GraphWidget : SrmWidget()

/** A placed widget and its settings. */
data class Placed(val id: Int, val prefs: WidgetPrefs)

/** What a widget shows: current values, and lines over time for graphs. */
interface WidgetData {
    fun value(m: Metric): Double?
    fun series(m: Metric, windowMin: Int, points: Int): Series
}

object Widgets {
    val providers: Map<WidgetKind, Class<out SrmWidget>> = mapOf(
        WidgetKind.DIGITS to DigitsWidget::class.java,
        WidgetKind.GAUGE to GaugeWidget::class.java,
        WidgetKind.GRAPH to GraphWidget::class.java,
    )

    /** Points per graph line in the 15-minute window: one per 5 s. */
    private const val RECENT_BUCKETS = 180
    private const val RECENT_BUCKET_MS = 5_000L
    /** Samples up to 75 s apart are joined (the 60 s screen-off samples); a longer pause is a gap. */
    private const val RECENT_MAX_GAP = 15
    /** In the minute history one missing minute is still joined; more is a gap. */
    private const val MINUTE_MAX_GAP = 2

    fun historyDir(context: Context) = File(context.filesDir, "history")

    /** Every placed widget of ours with its kind. */
    fun ids(context: Context): List<Pair<Int, WidgetKind>> {
        val manager = AppWidgetManager.getInstance(context) ?: return emptyList()
        return providers.flatMap { (kind, cls) ->
            runCatching { manager.getAppWidgetIds(ComponentName(context, cls)).toList() }.getOrDefault(emptyList()).map { it to kind }
        }
    }

    /** The kind of widget [id], or null when it isn't one of ours (a stray or forged id). */
    fun kindOf(context: Context, id: Int): WidgetKind? {
        val info = runCatching { AppWidgetManager.getInstance(context).getAppWidgetInfo(id) }.getOrNull() ?: return null
        if (info.provider.packageName != context.packageName) return null
        return providers.entries.firstOrNull { it.value.name == info.provider.className }?.key
    }

    /** Placed widgets with their stored settings (defaults for a widget without any). */
    fun placed(context: Context, stored: Map<Int, WidgetPrefs>): List<Placed> =
        ids(context).map { (id, kind) -> Placed(id, stored[id]?.takeIf { it.kind == kind } ?: WidgetPrefs(kind)) }

    /** A graph line for [m] over [windowMin] minutes, in at most [points] points. */
    fun series(history: History, m: Metric, windowMin: Int, points: Int, epochMs: Long, elapsedMs: Long): Series {
        if (windowMin <= 15) {
            val v = history.recent(m, elapsedMs, RECENT_BUCKETS, RECENT_BUCKET_MS)
            return Series(RenderMath.downsample(v, points), RenderMath.gapAfter(RECENT_MAX_GAP, v.size, points))
        }
        val v = history.minutes(m, epochMs, windowMin)
        return Series(RenderMath.downsample(v, points), RenderMath.gapAfter(MINUTE_MAX_GAP, v.size, points))
    }

    /**
     * Redraws every widget soon: the running service does it; otherwise, with widgets on,
     * the service is started; with widgets off (or when it can't start) each shows a message.
     */
    suspend fun refresh(context: Context) {
        pending = true
        refreshLock.withLock {
            // An earlier run that started after this request already covered it.
            if (!pending) return
            val wait = refreshedAt + REFRESH_MIN_MS - SystemClock.elapsedRealtime()
            if (refreshedAt > 0 && wait > 0) delay(wait)
            // Cleared before the work: a request during it runs once more afterwards, so the last one is never lost.
            pending = false
            refreshedAt = SystemClock.elapsedRealtime()
            refreshNow(context)
        }
    }

    private val refreshLock = Mutex()
    @Volatile private var pending = false
    private var refreshedAt = 0L
    /** At most one redraw request a second, however many broadcasts arrive. */
    private const val REFRESH_MIN_MS = 1_000L

    private suspend fun refreshNow(context: Context) {
        val app = SrmApp.of(context)
        WidgetService.instance?.let {
            it.refresh()
            return
        }
        val prefs = app.loadedPrefs()
        if (prefs.serviceWanted && WidgetService.start(context)) return
        val renderer = WidgetRenderer(context)
        placed(context, app.loadedWidgets()).forEach { w ->
            renderer.message(w, if (prefs.widgetsOn) Message.PAUSED else Message.OFF)
        }
    }

    /** Opens the app at [page] (and the line [anchor]); one intent per widget, so they don't replace each other. */
    fun open(context: Context, id: Int, page: Page, anchor: String? = null): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setData(Uri.parse("srm-widget://open/$id/${page.tab}"))
            .putExtra(MainActivity.EXTRA_PAGE, page.tab)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        anchor?.let { intent.putExtra(MainActivity.EXTRA_ANCHOR, it) }
        return PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

/** Why a widget shows text instead of values. */
enum class Message(val text: String) {
    OFF("widgets are off · tap to switch on"),
    PAUSED("widgets paused · tap to open SR Monitor"),
}

/**
 * Builds and sends the widgets' RemoteViews. It remembers what each widget shows, so an
 * unchanged widget is not sent again, and a digits widget whose layout stays the same
 * gets only its new values ([AppWidgetManager.partiallyUpdateAppWidget]).
 */
class WidgetRenderer(private val context: Context) {
    private val manager = AppWidgetManager.getInstance(context)
    // Read at each draw: a display size change doesn't restart the service.
    private val density get() = context.resources.displayMetrics.density
    /** Per widget: what its full layout was built from. */
    private val layouts = HashMap<Int, String>()
    /** Per widget: what its values were. */
    private val contents = HashMap<Int, String>()

    /** Forgets what was sent, so the next render sends everything again. */
    fun forget() {
        layouts.clear()
        contents.clear()
    }

    fun message(w: Placed, message: Message) {
        val key = "msg:$message:${w.prefs}"
        if (layouts[w.id] == key) return
        val rv = base(w)
        rv.setViewVisibility(R.id.msg, View.VISIBLE)
        rv.setTextViewText(R.id.msg, message.text)
        rv.setTextColor(R.id.msg, opaque(w.prefs.text))
        rv.setViewVisibility(if (w.prefs.kind == WidgetKind.DIGITS) R.id.content else R.id.image, View.GONE)
        // Off: the consent screen for widgets (or, with the consent given, it opens and the switch is one tap).
        // Paused: the app; on screen it starts the service again.
        val tap = when (message) {
            Message.OFF -> SettingsActivity.pendingIntent(context, w.id, Route.BACKGROUND_CONSENT, Feature.WIDGETS)
            Message.PAUSED -> Widgets.open(context, w.id, Page.SYS)
        }
        rv.setOnClickPendingIntent(R.id.root, tap)
        send(w.id, rv, partial = false)
        layouts[w.id] = key
        contents.remove(w.id)
    }

    fun render(w: Placed, data: WidgetData) {
        try {
            when (w.prefs.kind) {
                WidgetKind.DIGITS -> digits(w, data)
                WidgetKind.GAUGE, WidgetKind.GRAPH -> image(w, data)
            }
        } catch (e: Exception) {
            // One broken widget must not stop the others (or the service).
            Log.w("SRM", "widget ${w.id} failed", e)
        }
    }

    private fun digits(w: Placed, data: WidgetData) {
        val p = w.prefs
        val metrics = Metric.of(p.metrics)
        val values = metrics.map { data.value(it) }
        val texts = metrics.mapIndexed { i, m -> m.format(values[i]) }
        val colours = metrics.mapIndexed { i, m -> RenderMath.colour(m, values[i], p.byState, p.accent) }
        val layoutKey = "digits:$p"
        val content = texts.joinToString("|") + colours.joinToString("|")
        if (layouts[w.id] == layoutKey && contents[w.id] == content) return
        val partial = layouts[w.id] == layoutKey
        val rv = if (partial) RemoteViews(context.packageName, R.layout.widget_digits) else base(w)
        if (!partial) {
            rv.setViewVisibility(R.id.msg, View.GONE)
            rv.setViewVisibility(R.id.content, View.VISIBLE)
            val rows = (metrics.size + 1) / 2
            ROWS.forEachIndexed { r, id -> rv.setViewVisibility(id, if (r < rows) View.VISIBLE else View.GONE) }
        }
        CELLS.indices.forEach { i ->
            val m = metrics.getOrNull(i)
            if (!partial) {
                rv.setViewVisibility(CELLS[i], if (m != null) View.VISIBLE else View.GONE)
                if (m != null) {
                    rv.setViewVisibility(LABELS[i], if (p.labels) View.VISIBLE else View.GONE)
                    rv.setTextViewText(LABELS[i], m.label)
                    rv.setTextColor(LABELS[i], withAlpha(p.text, LABEL_ALPHA))
                }
            }
            if (m != null) {
                rv.setTextViewText(VALUES[i], texts[i])
                rv.setTextColor(VALUES[i], opaque(colours[i]))
            }
        }
        send(w.id, rv, partial)
        layouts[w.id] = layoutKey
        contents[w.id] = content
    }

    private fun image(w: Placed, data: WidgetData) {
        val p = w.prefs
        val metrics = Metric.of(p.metrics)
        if (metrics.isEmpty()) return
        val (wDp, hDp) = sizeDp(w.id)
        val size = RenderMath.bitmapSize(wDp, hDp, density)
        val values = metrics.map { data.value(it) }
        val layoutKey = "${p.kind}:$p:${size.width}x${size.height}@$density"
        val series = if (p.kind == WidgetKind.GRAPH) metrics.map { data.series(it, p.windowMin, size.width / 2) } else emptyList()
        val content = values.joinToString("|") { metricsText(it) } + series.joinToString("|") { it.values.contentHashCode().toString() }
        if (layouts[w.id] == layoutKey && contents[w.id] == content) return
        val bitmap = when (p.kind) {
            WidgetKind.GAUGE -> WidgetDraw.gauge(size, density, p, metrics[0], values[0])
            else -> WidgetDraw.graph(size, density, p, metrics, values, series)
        }
        // Always a full update: partial updates with bitmaps pile up in the launcher's copy of the views.
        val rv = base(w)
        rv.setViewVisibility(R.id.msg, View.GONE)
        rv.setViewVisibility(R.id.image, View.VISIBLE)
        rv.setImageViewBitmap(R.id.image, bitmap)
        rv.setContentDescription(R.id.image, metrics.mapIndexed { i, m -> "${m.title} ${m.format(values[i])}" }.joinToString(", "))
        send(w.id, rv, partial = false)
        layouts[w.id] = layoutKey
        contents[w.id] = content
    }

    private fun metricsText(v: Double?) = v?.let { "%.3f".format(java.util.Locale.US, it) } ?: "-"

    /** The full layout with the background and the tap target. */
    private fun base(w: Placed): RemoteViews {
        val layout = if (w.prefs.kind == WidgetKind.DIGITS) R.layout.widget_digits else R.layout.widget_image
        val rv = RemoteViews(context.packageName, layout)
        rv.setInt(R.id.bg, "setColorFilter", opaque(w.prefs.background))
        rv.setInt(R.id.bg, "setImageAlpha", WidgetPrefs.alpha(w.prefs.transparency))
        val page = Metric.of(w.prefs.metrics).firstOrNull()?.page ?: Page.SYS
        rv.setOnClickPendingIntent(R.id.root, Widgets.open(context, w.id, page))
        return rv
    }

    private fun send(id: Int, rv: RemoteViews, partial: Boolean) {
        try {
            if (partial) manager.partiallyUpdateAppWidget(id, rv) else manager.updateAppWidget(id, rv)
        } catch (e: RuntimeException) {
            // Too large for the binder, or the host went away: draw it in full next time.
            Log.w("SRM", "widget $id update failed", e)
            layouts.remove(id)
            contents.remove(id)
        }
    }

    /** The widget's size in dp as the launcher reports it for the current orientation. */
    private fun sizeDp(id: Int): Pair<Int, Int> {
        val o = runCatching { manager.getAppWidgetOptions(id) }.getOrNull() ?: return 0 to 0
        val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return if (landscape) {
            o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH) to o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        } else {
            o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) to o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        }
    }

    private companion object {
        val ROWS = intArrayOf(R.id.row0, R.id.row1, R.id.row2)
        val CELLS = intArrayOf(R.id.cell0, R.id.cell1, R.id.cell2, R.id.cell3, R.id.cell4, R.id.cell5)
        val LABELS = intArrayOf(R.id.label0, R.id.label1, R.id.label2, R.id.label3, R.id.label4, R.id.label5)
        val VALUES = intArrayOf(R.id.value0, R.id.value1, R.id.value2, R.id.value3, R.id.value4, R.id.value5)
        const val LABEL_ALPHA = 0xB0

        fun opaque(rgb: Int) = rgb or (0xFF shl 24)
        fun withAlpha(rgb: Int, alpha: Int) = (rgb and 0xFFFFFF) or (alpha shl 24)
    }
}
