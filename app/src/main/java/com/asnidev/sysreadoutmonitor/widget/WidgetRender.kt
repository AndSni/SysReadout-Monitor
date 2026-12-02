package com.asnidev.sysreadoutmonitor.widget

import com.asnidev.sysreadoutmonitor.ui.settings.Contrast
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.asnidev.sysreadoutmonitor.term.Tone
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A widget's size in pixels, and how much smaller than the real size it is drawn (1 = full size). */
data class PixelSize(val width: Int, val height: Int, val scale: Float)

/** One line of a graph: points oldest first (NaN = gap), joined only across at most [maxGap] steps. */
class Series(val values: FloatArray, val maxGap: Int)

/** The arithmetic of the widget drawings, apart from Android so it can be tested. */
object RenderMath {
    /**
     * At most this many pixels per bitmap (600 KB as ARGB_8888). The system limits the bitmap
     * memory of each widget, and a bitmap goes through a binder call that must stay under 1 MB.
     */
    const val MAX_PIXELS = 150_000
    const val FALLBACK_DP = 110

    /** The bitmap for a widget of [widthDp] × [heightDp]: full size when it fits [maxPixels], else scaled down evenly. */
    fun bitmapSize(widthDp: Int, heightDp: Int, density: Float, maxPixels: Int = MAX_PIXELS): PixelSize {
        val w = (widthDp.takeIf { it > 0 } ?: FALLBACK_DP) * density
        val h = (heightDp.takeIf { it > 0 } ?: FALLBACK_DP) * density
        val scale = min(1.0, sqrt(maxPixels / (w.toDouble() * h))).toFloat()
        return PixelSize(max(1, (w * scale).toInt()), max(1, (h * scale).toInt()), scale)
    }

    /**
     * [values] in at most [points] buckets, each the average of its non-NaN values (NaN when it
     * has none). Shorter input comes back unchanged.
     */
    fun downsample(values: FloatArray, points: Int): FloatArray {
        if (points <= 0 || values.size <= points) return values.copyOf()
        return FloatArray(points) { b ->
            val from = (b.toLong() * values.size / points).toInt()
            val to = ((b + 1).toLong() * values.size / points).toInt()
            var sum = 0.0
            var n = 0
            for (i in from until to) if (!values[i].isNaN()) {
                sum += values[i]
                n++
            }
            if (n == 0) Float.NaN else (sum / n).toFloat()
        }
    }

    /** The largest gap still joined after downsampling [size] points to [points]. */
    fun gapAfter(maxGap: Int, size: Int, points: Int): Int {
        if (points <= 0 || size <= points) return maxGap
        return max(1, ceil(maxGap * points.toDouble() / size).toInt())
    }

    /**
     * The runs of points to join with lines: neighbours (by index) no more than [maxGap]
     * apart. A run of one point is drawn as a dot; a longer distance is a gap.
     */
    fun segments(values: FloatArray, maxGap: Int): List<IntArray> {
        val out = ArrayList<IntArray>()
        val run = ArrayList<Int>()
        var last = -1
        values.forEachIndexed { i, v ->
            if (v.isNaN()) return@forEachIndexed
            if (last >= 0 && i - last > maxGap) {
                out += run.toIntArray()
                run.clear()
            }
            run += i
            last = i
        }
        if (run.isNotEmpty()) out += run.toIntArray()
        return out
    }

    /**
     * The y range of a graph: the metric's own range for percentages, else the data's with a margin.
     * The range includes [current], because the series holds averages and can miss the latest sample.
     */
    fun range(values: FloatArray, metric: Metric, current: Double? = null): Pair<Double, Double> {
        if (metric.min == 0.0 && metric.max == 100.0) return 0.0 to 100.0
        val real = withCurrent(values, current)
        if (real.isEmpty()) return metric.min to metric.max
        val lo = real.min().toDouble()
        val hi = real.max().toDouble()
        val pad = if (hi - lo < 1e-9) max(1.0, kotlin.math.abs(hi) * 0.05) else (hi - lo) * 0.1
        return (if (lo >= 0 && lo - pad < 0) 0.0 else lo - pad) to hi + pad
    }

    /** Min and max of the line in the window and the current value, null when there are none. */
    fun minMax(values: FloatArray, current: Double? = null): Pair<Float, Float>? {
        val real = withCurrent(values, current)
        return if (real.isEmpty()) null else real.min() to real.max()
    }

    /** The real values of a series, plus [current] when it is not null and not NaN. */
    private fun withCurrent(values: FloatArray, current: Double?): List<Float> {
        val real = values.filter { !it.isNaN() }
        return if (current == null || current.isNaN()) real else real + current.toFloat()
    }

    /**
     * The colour of a value: green, yellow or red by its state when [byState] and the metric has one, else [accent].
     * A state colour keeps the Breeze value on a background it reads on; on one where it has less than
     * [MIN_CONTRAST]:1 (orange and green on the Light preset) it gets a darker (on a light background) or lighter
     * variant of the same hue ([readable]). The accent is the user's choice and stays as it is.
     */
    fun colour(metric: Metric, value: Double?, byState: Boolean, accent: Int, background: Int = BREEZE_BACKGROUND): Int {
        val tone = if (byState && value != null && !value.isNaN()) metric.tone(value) else null
        return when (tone) {
            Tone.GOOD -> readable(GREEN, background)
            Tone.WARN -> readable(YELLOW, background)
            Tone.CRIT -> readable(RED, background)
            else -> accent
        }
    }

    /** Values are large text: WCAG's 3:1. */
    const val MIN_CONTRAST = 3.0

    private const val BREEZE_BACKGROUND = 0x232627

    /** [rgb] mixed towards black (light [background]) or white (dark one) in 4 % steps until it reads at [MIN_CONTRAST]. */
    fun readable(rgb: Int, background: Int): Int {
        if (Contrast.ratio(rgb, background) >= MIN_CONTRAST) return rgb
        val target = if (Contrast.luminance(background) > 0.18) 0x000000 else 0xFFFFFF
        var best = rgb
        for (step in 1..25) {
            best = mix(rgb, target, step * 0.04f)
            if (Contrast.ratio(best, background) >= MIN_CONTRAST) break
        }
        return best
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val x = (a shr shift) and 0xFF
            val y = (b shr shift) and 0xFF
            return (x + (y - x) * t).toInt().coerceIn(0, 255)
        }
        return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    // Breeze's state colours, as on the pages.
    const val GREEN = 0x11D116
    const val YELLOW = 0xF67400
    const val RED = 0xED1515

    /** The window as the graph labels it. */
    fun windowLabel(minutes: Int): String = if (minutes < 60) "${minutes}m" else "${minutes / 60}h"
}

/** Gauges and graphs drawn to bitmaps; text in the phone's default font, not Hack. */
object WidgetDraw {

    private fun opaque(rgb: Int) = rgb or (0xFF shl 24)

    private fun withAlpha(rgb: Int, alpha: Int) = (rgb and 0xFFFFFF) or (alpha shl 24)

    private fun textPaint(size: Float, rgb: Int, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        textSize = size
        color = opaque(rgb)
    }

    /** Shrinks [paint]'s text until [text] fits in [width]. */
    private fun fit(paint: Paint, text: String, width: Float) {
        val w = paint.measureText(text)
        if (w > width && w > 0) paint.textSize = paint.textSize * width / w
    }

    /** A 270° arc with the value in the middle and, below it, the label. */
    fun gauge(size: PixelSize, density: Float, prefs: WidgetPrefs, metric: Metric, value: Double?): Bitmap {
        val bmp = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val dp = density * size.scale
        val side = min(size.width, size.height).toFloat()
        val stroke = max(3 * dp, side * 0.08f)
        val r = (side - stroke) / 2f - 10 * dp
        val cx = size.width / 2f
        val cy = size.height / 2f + side * 0.04f
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
            color = withAlpha(prefs.text, 0x40)
        }
        c.drawArc(oval, 135f, 270f, false, track)
        if (value != null && !value.isNaN()) {
            val f = metric.fraction(value).toFloat()
            track.color = opaque(RenderMath.colour(metric, value, prefs.byState, prefs.accent, prefs.background))
            if (f > 0f) c.drawArc(oval, 135f, 270f * f, false, track)
        }
        val big = textPaint(r * 0.55f, prefs.text, bold = true).apply { textAlign = Paint.Align.CENTER }
        val text = metric.format(value)
        fit(big, text, r * 1.5f)
        c.drawText(text, cx, cy + big.textSize * 0.35f, big)
        if (prefs.labels) {
            val small = textPaint(r * 0.24f, prefs.text).apply {
                textAlign = Paint.Align.CENTER
                alpha = 0xB0
            }
            fit(small, metric.label, r * 1.3f)
            c.drawText(metric.label, cx, cy + r * 0.62f, small)
        }
        return bmp
    }

    /**
     * Lines of one or two metrics over the window. The top line has each label and its
     * current value; the bottom line each min and max in the window. Gaps stay empty.
     */
    fun graph(
        size: PixelSize,
        density: Float,
        prefs: WidgetPrefs,
        metrics: List<Metric>,
        values: List<Double?>,
        series: List<Series>,
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val dp = density * size.scale
        val pad = 8 * dp
        val textSize = min(13 * dp, size.height / 7f).coerceAtLeast(6 * dp)
        val colours = metrics.mapIndexed { i, m ->
            if (i == 0) RenderMath.colour(m, values.getOrNull(0), prefs.byState, prefs.accent, prefs.background) else prefs.text
        }

        // Top: "bat 74%   mem 61%" on the left, the window on the right.
        var x = pad
        val top = pad + textSize
        metrics.forEachIndexed { i, m ->
            if (prefs.labels) {
                val label = textPaint(textSize, prefs.text).apply { alpha = 0xB0 }
                c.drawText(m.label + " ", x, top, label)
                x += label.measureText(m.label + " ")
            }
            val v = textPaint(textSize, colours[i], bold = true)
            val s = m.format(values.getOrNull(i))
            c.drawText(s, x, top, v)
            x += v.measureText(s) + 10 * dp
        }
        val window = textPaint(textSize * 0.85f, prefs.text).apply {
            textAlign = Paint.Align.RIGHT
            alpha = 0x90
        }
        c.drawText(RenderMath.windowLabel(prefs.windowMin), size.width - pad, top, window)

        // Bottom: min–max of each line.
        val bottom = size.height - pad
        val showRange = size.height > 70 * dp
        if (showRange) {
            var bx = pad
            metrics.forEachIndexed { i, m ->
                val mm = RenderMath.minMax(series.getOrNull(i)?.values ?: FloatArray(0), values.getOrNull(i)) ?: return@forEachIndexed
                val p = textPaint(textSize * 0.85f, colours[i]).apply { alpha = 0xC0 }
                val s = "${m.format(mm.first.toDouble())}–${m.format(mm.second.toDouble())}"
                c.drawText(s, bx, bottom, p)
                bx += p.measureText(s) + 10 * dp
            }
        }

        // The plot area between the two text lines.
        val plotTop = top + textSize * 0.6f + 4 * dp
        val plotBottom = if (showRange) bottom - textSize - 4 * dp else bottom
        if (plotBottom - plotTop < 4 * dp) return bmp
        val left = pad
        val right = size.width - pad
        val grid = Paint().apply {
            color = withAlpha(prefs.text, 0x30)
            strokeWidth = max(1f, dp)
        }
        c.drawLine(left, plotBottom, right, plotBottom, grid)

        metrics.forEachIndexed { i, m ->
            val s = series.getOrNull(i) ?: return@forEachIndexed
            if (s.values.isEmpty()) return@forEachIndexed
            val (lo, hi) = RenderMath.range(s.values, m, values.getOrNull(i))
            val span = (hi - lo).takeIf { it > 0 } ?: 1.0
            val n = s.values.size
            fun px(k: Int) = left + (right - left) * (if (n <= 1) 1f else k / (n - 1f))
            fun py(v: Float) = (plotBottom - (plotBottom - plotTop) * ((v - lo) / span)).toFloat().coerceIn(plotTop, plotBottom)
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = max(1.5f, 2 * dp)
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
                color = opaque(colours[i])
            }
            val dot = Paint(line).apply { style = Paint.Style.FILL }
            RenderMath.segments(s.values, s.maxGap).forEach { run ->
                if (run.size == 1) {
                    c.drawCircle(px(run[0]), py(s.values[run[0]]), line.strokeWidth, dot)
                } else {
                    val path = Path()
                    run.forEachIndexed { j, k -> if (j == 0) path.moveTo(px(k), py(s.values[k])) else path.lineTo(px(k), py(s.values[k])) }
                    c.drawPath(path, line)
                }
            }
        }
        return bmp
    }
}
