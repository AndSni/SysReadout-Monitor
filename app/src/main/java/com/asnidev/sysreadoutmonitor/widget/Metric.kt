package com.asnidev.sysreadoutmonitor.widget

import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.log.ProbeReader
import com.asnidev.sysreadoutmonitor.monitor.CoreTicks
import com.asnidev.sysreadoutmonitor.page.Page
import com.asnidev.sysreadoutmonitor.term.Thresholds
import com.asnidev.sysreadoutmonitor.term.Tone
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * One value a widget or the notification can show. [min]..[max] is the gauge's range;
 * [access] is what the value needs ([Access.SHIZUKU] ones are optional extras);
 * a tap on the widget opens [page].
 */
enum class Metric(
    val id: String,
    val label: String,
    val title: String,
    val min: Double,
    val max: Double,
    val access: Access,
    val page: Page,
) {
    BAT("bat", "bat", "battery level", 0.0, 100.0, Access.NONE, Page.POWER),
    BAT_TEMP("bat_temp", "bat °C", "battery temperature", 15.0, 60.0, Access.NONE, Page.POWER),
    BAT_MA("bat_ma", "current", "battery current, mA", -3000.0, 3000.0, Access.NONE, Page.POWER),
    BAT_W("bat_w", "power", "battery power, W", -15.0, 15.0, Access.NONE, Page.POWER),
    MEM("mem", "mem", "memory used", 0.0, 100.0, Access.NONE, Page.MEM),
    SWAP("swap", "swap", "swap used", 0.0, 100.0, Access.NONE, Page.MEM),
    CLOCK("clock", "clock", "average cpu clock, % of maximum", 0.0, 100.0, Access.NONE, Page.CPU),
    STORAGE("storage", "storage", "internal storage used", 0.0, 100.0, Access.NONE, Page.STORAGE),
    NET_DOWN("net_down", "down", "network download speed", 0.0, NET_MAX, Access.NONE, Page.NET),
    NET_UP("net_up", "up", "network upload speed", 0.0, NET_MAX, Access.NONE, Page.NET),
    WIFI("wifi", "wifi", "wi-fi signal, dBm", -100.0, -40.0, Access.NONE, Page.NET),
    CELL("cell", "cell", "mobile signal, dBm", -120.0, -50.0, Access.NONE, Page.NET),
    STEPS("steps", "steps", "steps today", 0.0, 10_000.0, Access.ACTIVITY, Page.SENSORS),
    SCREEN("screen", "screen", "screen time today", 0.0, 480.0, Access.USAGE, Page.APPS),
    CPU("cpu", "cpu", "cpu load (shizuku)", 0.0, 100.0, Access.SHIZUKU, Page.CPU),
    LOAD1("load1", "load", "load average, 1 min (shizuku)", 0.0, 8.0, Access.SHIZUKU, Page.CPU),
    TEMP_MAX("temp_max", "temp", "highest temperature (shizuku)", 20.0, 80.0, Access.SHIZUKU, Page.CPU);

    /** Green, yellow or red from [Thresholds]; null for values that have no good or bad (clock, speed, steps). */
    fun tone(v: Double): Tone? = when (this) {
        BAT -> Thresholds.battery(v.roundToInt())
        BAT_TEMP, TEMP_MAX -> Thresholds.temperature(v)
        MEM, SWAP, CPU -> Thresholds.load(v)
        STORAGE -> Thresholds.storage(v)
        WIFI, CELL -> Thresholds.dbm(v.roundToInt())
        else -> null
    }

    /** The value as the widget writes it, with its unit; `--` when there is none. */
    fun format(v: Double?): String {
        if (v == null || v.isNaN()) return NONE
        return when (this) {
            BAT, MEM, SWAP, CLOCK, STORAGE, CPU -> "${v.roundToInt()}%"
            BAT_TEMP, TEMP_MAX -> String.format(Locale.US, "%.1f°C", v)
            BAT_MA -> "${v.roundToInt()}mA"
            BAT_W -> String.format(Locale.US, "%.2fW", v)
            NET_DOWN, NET_UP -> ProbeReader.bytes(v.toLong()) + "/s"
            WIFI, CELL -> "${v.roundToInt()}dBm"
            STEPS -> v.roundToInt().toString()
            SCREEN -> v.roundToInt().let { m -> if (m >= 60) String.format(Locale.US, "%dh%02dm", m / 60, m % 60) else "${m}m" }
            LOAD1 -> String.format(Locale.US, "%.2f", v)
        }
    }

    /** How full a gauge is, 0..1. Network speeds use a log scale: 1 KB/s and 10 MB/s both stay readable. */
    fun fraction(v: Double): Double {
        if (v.isNaN()) return 0.0
        val f = when (this) {
            NET_DOWN, NET_UP -> if (v <= 1.0) 0.0 else log10(v) / log10(max)
            else -> (v - min) / (max - min)
        }
        return f.coerceIn(0.0, 1.0)
    }

    val needsShizuku: Boolean get() = access == Access.SHIZUKU

    companion object {
        const val NONE = "--"
        val byId: Map<String, Metric> = entries.associateBy { it.id }

        /** Known metrics among [ids], in order, without repeats. */
        fun of(ids: List<String>): List<Metric> = ids.mapNotNull(byId::get).distinct()
    }
}

/** 100 MB/s: the top of the log-scale gauge for network speeds. */
private const val NET_MAX = 100.0 * 1024 * 1024

/** The arithmetic behind the metrics, kept apart from Android so it can be tested. */
object MetricMath {

    /** Used share in %, from a total and the part still free. */
    fun usedPercent(total: Long, free: Long): Double? =
        if (total <= 0) null else ((total - free.coerceIn(0, total)) * 100.0 / total)

    /** Swap used % from `/proc/meminfo`; null without swap. */
    fun swapPercent(meminfo: String): Double? {
        fun kb(key: String) = Regex("^$key:\\s+(\\d+)", RegexOption.MULTILINE).find(meminfo)?.groupValues?.get(1)?.toLongOrNull()
        val total = kb("SwapTotal") ?: return null
        return usedPercent(total, kb("SwapFree") ?: total)
    }

    /** Average clock of the cores that report one, as % of each core's maximum. */
    fun clockPercent(current: List<Long?>, maximum: List<Long?>): Double? {
        val shares = current.indices.mapNotNull { i ->
            val cur = current[i] ?: return@mapNotNull null
            val top = maximum.getOrNull(i)?.takeIf { it > 0 } ?: return@mapNotNull null
            (cur.toDouble() / top).coerceIn(0.0, 1.0)
        }
        return if (shares.isEmpty()) null else shares.average() * 100
    }

    /** Bytes per second between two counter readings; null on the first reading, a reset or no counter (-1). */
    fun rate(before: Long, after: Long, ms: Long): Double? =
        if (ms <= 0 || before < 0 || after < before) null else (after - before) * 1000.0 / ms

    /**
     * Most devices report battery current in µA, a few in mA. No phone draws 20 A, so a
     * reading above 20 000 can only be µA (the same rule as the power page).
     */
    fun isMicroamps(raw: Int): Boolean = abs(raw) > 20_000

    fun milliamps(raw: Int, microamps: Boolean): Double = if (microamps) raw / 1000.0 else raw.toDouble()

    fun watts(millivolts: Int, milliamps: Double): Double = millivolts / 1000.0 * milliamps / 1000.0

    /** CPU load in % of all cores between two `/proc/stat` readings. */
    fun cpuLoad(before: Map<Int, CoreTicks>, after: Map<Int, CoreTicks>): Double? {
        var busy = 0L
        var total = 0L
        after.forEach { (core, b) ->
            val a = before[core] ?: return@forEach
            if (b.total > a.total) {
                busy += (b.busy - a.busy).coerceAtLeast(0)
                total += b.total - a.total
            }
        }
        return if (total <= 0) null else (busy * 100.0 / total).coerceIn(0.0, 100.0)
    }

    /** The 1-minute load average from `/proc/loadavg`. */
    fun loadAverage(text: String): Double? = text.trim().substringBefore(' ').toDoubleOrNull()

    /** The highest of the temperatures, in °C. */
    fun maxTemperature(temps: Map<String, Float>): Double? = temps.values.maxOrNull()?.toDouble()
}
