package com.asnidev.sysreadoutmonitor.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import com.asnidev.sysreadoutmonitor.term.Tone
import kotlin.math.min
import kotlin.math.roundToInt

/** The status-bar value's icon text and rules (spec 4.4). Pure. */
object StatusIcon {

    /** The values that fit in the icon as at most 3 characters (spec 4.4). */
    val ELIGIBLE: Set<Metric> = setOf(
        Metric.BAT, Metric.BAT_TEMP, Metric.MEM, Metric.SWAP, Metric.CLOCK, Metric.STORAGE, Metric.CPU, Metric.TEMP_MAX,
    )

    const val NO_FIT = "Does not fit in the status bar icon. Use it in the readout or a widget."

    fun eligible(m: Metric): Boolean = m in ELIGIBLE

    /** Why [m] cannot be the status-bar value; null when it can. */
    fun reason(m: Metric): String? = if (eligible(m)) null else NO_FIT

    /**
     * The digits of [v] for the icon: a whole number without unit (`37`, `100`, `-5`), `--`
     * without a value, null for a metric that does not fit. Kept to 3 characters.
     */
    fun iconText(m: Metric, v: Double?): String? {
        if (!eligible(m)) return null
        if (v == null || v.isNaN() || v.isInfinite()) return Metric.NONE
        return v.roundToInt().coerceIn(-99, 999).toString()
    }

    /** The inverted style: only with [invertCritical] on and [v] at the critical level of the thresholds. */
    fun inverted(m: Metric, v: Double?, invertCritical: Boolean): Boolean =
        invertCritical && v != null && !v.isNaN() && m.tone(v) == Tone.CRIT
}

/**
 * When the status-bar notification is posted again (spec 4.4). Pure.
 *
 * A changed setup (another value, lock mode or style switch) posts at once. A changed icon (its
 * text or the inverted state) posts only when [minMs] passed since the last post. Nothing else
 * posts: the title alone (a temperature's decimal) does not, which keeps us far below Android's
 * rate limit.
 */
object StatusGate {
    fun due(lastSetup: String?, setup: String, lastIcon: String?, icon: String, lastAtMs: Long, nowMs: Long, minMs: Long): Boolean = when {
        setup != lastSetup -> true
        icon == lastIcon -> false
        else -> nowMs - lastAtMs >= minMs
    }
}

/** How the icon text is drawn in the 96 px square. */
data class IconSpec(val textSizePx: Float, val scaleX: Float, val baselinePx: Float)

/**
 * The layout of spec 4.4. Pure: [measure] gives the width of a text at a text size (scale 1).
 * - 1 or 2 characters: digit height about 64 px.
 * - 3 characters: about 56 px, squeezed with a text scale of about 0.75.
 * - Anything still too wide is squeezed more, down to [MIN_SCALE_X], then made smaller.
 */
object IconLayout {
    const val SIZE = 96
    /** Free space at each side. */
    private const val MARGIN = 2f
    /** The digit height of a sans font as a share of the text size. */
    const val DIGIT_HEIGHT = 0.72f
    private const val HEIGHT_2 = 64f
    private const val HEIGHT_3 = 56f
    private const val SCALE_3 = 0.75f
    const val MIN_SCALE_X = 0.6f

    fun fit(text: String, measure: (String, Float) -> Float): IconSpec {
        val maxWidth = SIZE - 2 * MARGIN
        var size = (if (text.length >= 3) HEIGHT_3 else HEIGHT_2) / DIGIT_HEIGHT
        var scale = if (text.length >= 3) SCALE_3 else 1f
        val width = measure(text, size)
        if (width > 0 && width * scale > maxWidth) scale = maxWidth / width
        if (scale < MIN_SCALE_X) {
            // Too wide even squeezed: a smaller text at the smallest scale.
            size *= scale / MIN_SCALE_X
            scale = MIN_SCALE_X
        }
        scale = min(scale, 1f)
        val baseline = (SIZE + size * DIGIT_HEIGHT) / 2f
        return IconSpec(size, scale, baseline)
    }
}

/**
 * Draws the status-bar icon: white digits on transparent (Android keeps only the alpha), or
 * inverted (the digits cut out of a filled rounded square). 96 x 96 px, ARGB_8888. Remembers the
 * last bitmap, so the same text is drawn once. Not thread-safe: one thread (the service's).
 */
class StatusIconRenderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private var lastKey: String? = null
    private var last: Bitmap? = null

    fun draw(text: String, inverted: Boolean): Bitmap {
        val key = "$text|$inverted"
        last?.takeIf { key == lastKey }?.let { return it }
        val size = IconLayout.SIZE
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val spec = IconLayout.fit(text) { s, px ->
            paint.textSize = px
            paint.textScaleX = 1f
            paint.measureText(s)
        }
        paint.textSize = spec.textSizePx
        paint.textScaleX = spec.scaleX
        if (inverted) {
            paint.xfermode = null
            canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), size * 0.2f, size * 0.2f, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        canvas.drawText(text, size / 2f, spec.baselinePx, paint)
        paint.xfermode = null
        lastKey = key
        last = bitmap
        return bitmap
    }
}
