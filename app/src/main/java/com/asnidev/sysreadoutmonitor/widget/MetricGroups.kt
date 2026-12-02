package com.asnidev.sysreadoutmonitor.widget

import com.asnidev.sysreadoutmonitor.log.Access

/** The groups of the values pickers (spec 3.3 and 4.5). */
enum class MetricGroup(val title: String) {
    BATTERY("Battery"),
    MEMORY("Memory and storage"),
    CPU("CPU and temperature"),
    NETWORK("Network"),
    ACTIVITY("Activity"),
}

/** Which group each [Metric] is in, and what it needs. Pure. */
object MetricGroups {

    fun group(m: Metric): MetricGroup = when (m) {
        Metric.BAT, Metric.BAT_TEMP, Metric.BAT_MA, Metric.BAT_W -> MetricGroup.BATTERY
        Metric.MEM, Metric.SWAP, Metric.STORAGE -> MetricGroup.MEMORY
        Metric.CLOCK, Metric.CPU, Metric.LOAD1, Metric.TEMP_MAX -> MetricGroup.CPU
        Metric.NET_DOWN, Metric.NET_UP, Metric.WIFI, Metric.CELL -> MetricGroup.NETWORK
        Metric.STEPS, Metric.SCREEN -> MetricGroup.ACTIVITY
    }

    /** What [m] needs to show a value (Shizuku, usage access, a permission); null for nothing. */
    fun needs(m: Metric): Access? = m.access.takeIf { it != Access.NONE }

    /** Every metric in its group, the groups and the metrics in their declared order. */
    fun grouped(): List<Pair<MetricGroup, List<Metric>>> =
        MetricGroup.entries.map { g -> g to Metric.entries.filter { group(it) == g } }

    /**
     * The name the settings screens show. Display text only: [Metric.id], [Metric.label] and
     * [Metric.title] (read by the widget's content description and the terminal) stay.
     * "(Shizuku)" is not in the name: the picker shows the need as its own line.
     */
    fun title(m: Metric): String = when (m) {
        Metric.BAT -> "Battery level"
        Metric.BAT_TEMP -> "Battery temperature"
        Metric.BAT_MA -> "Battery current (mA)"
        Metric.BAT_W -> "Battery power (W)"
        Metric.MEM -> "Memory used"
        Metric.SWAP -> "Swap used"
        Metric.STORAGE -> "Internal storage used"
        Metric.CLOCK -> "CPU clock speed (% of maximum)"
        Metric.CPU -> "CPU load"
        Metric.LOAD1 -> "Load average (1 min)"
        Metric.TEMP_MAX -> "Highest temperature"
        Metric.NET_DOWN -> "Download speed"
        Metric.NET_UP -> "Upload speed"
        Metric.WIFI -> "Wi-Fi signal (dBm)"
        Metric.CELL -> "Mobile signal (dBm)"
        Metric.STEPS -> "Steps today"
        Metric.SCREEN -> "Screen time today"
    }
}
