package com.asnidev.sysreadoutmonitor.ui.widgetconfig

import com.asnidev.sysreadoutmonitor.widget.SizeDp
import com.asnidev.sysreadoutmonitor.widget.WidgetKind
import kotlin.math.min

/**
 * The size of the configure screen's preview (spec 3.2). Pure.
 *
 * The launcher's size of the widget when it reports one; otherwise 4 x 2 cells (digits, graph)
 * or 2 x 2 cells (gauge), as dp from Android's cell formula `73 × n − 16` (the size that a
 * phone launcher in portrait gives n cells, from the Android widget design guidelines).
 */
object WidgetPreviewSize {

    /** Default (columns, rows) of [kind]. */
    fun cells(kind: WidgetKind): Pair<Int, Int> = when (kind) {
        WidgetKind.GAUGE -> 2 to 2
        WidgetKind.DIGITS, WidgetKind.GRAPH -> 4 to 2
    }

    /** dp of [n] cells (n of at least 1). */
    fun cellsToDp(n: Int): Int = 73 * n.coerceAtLeast(1) - 16

    fun default(kind: WidgetKind): SizeDp = cells(kind).let { (c, r) -> SizeDp(cellsToDp(c), cellsToDp(r)) }

    /** The size to draw: [reported] when the launcher knows it, else the default of [kind]. */
    fun of(kind: WidgetKind, reported: SizeDp?): SizeDp = reported?.takeIf { it.known } ?: default(kind)

    /**
     * The scale (at most 1) that fits [size] into [maxWidthDp] × [maxHeightDp] with the same
     * aspect ratio. The preview draws at the real size and shrinks only when the space is smaller.
     */
    fun scale(size: SizeDp, maxWidthDp: Float, maxHeightDp: Float): Float {
        if (!size.known || maxWidthDp <= 0f || maxHeightDp <= 0f) return 1f
        return min(1f, min(maxWidthDp / size.width, maxHeightDp / size.height))
    }
}
