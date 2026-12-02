package com.asnidev.sysreadoutmonitor.widget

/**
 * The text of the permanent readout (spec 4.3): [title] has the first 3 values on one line,
 * [text] the others (null when there are none), [bigLines] one value a line for the expanded view.
 */
data class ReadoutLines(val title: String, val text: String?, val bigLines: List<String>)

/** The texts of the two notification types. Pure. (Not `ReadoutText`: that is the settings card's.) */
object NotifText {
    /** Values on the collapsed title line. */
    const val TITLE_VALUES = 3
    const val EMPTY = "SR Monitor live readout"
    const val SERVICE = "SR Monitor live widgets are on"
    /** The lock-screen version of a notification with values hidden. */
    const val READOUT_PUBLIC = "Live readout is on"

    fun readout(metrics: List<Metric>, values: Map<Metric, Double?>): ReadoutLines {
        if (metrics.isEmpty()) return ReadoutLines(EMPTY, null, emptyList())
        fun short(m: Metric) = "${m.label} ${m.format(values[m])}"
        return ReadoutLines(
            title = metrics.take(TITLE_VALUES).joinToString(" · ", transform = ::short),
            text = metrics.drop(TITLE_VALUES).takeIf { it.isNotEmpty() }?.joinToString(" · ", transform = ::short),
            bigLines = metrics.map { "${MetricGroups.title(it)}  ${it.format(values[it])}" },
        )
    }

    /** "Memory used 61%", or "Memory used not available". */
    fun statusTitle(m: Metric, v: Double?): String =
        if (v == null || v.isNaN()) "${MetricGroups.title(m)} not available" else "${MetricGroups.title(m)} ${m.format(v)}"

    /** The status-bar value's second line. */
    fun statusText(intervalSec: Int): String = "Updated live · every $intervalSec s"
}
