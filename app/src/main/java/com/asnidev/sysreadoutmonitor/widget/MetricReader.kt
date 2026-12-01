package com.asnidev.sysreadoutmonitor.widget

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.telephony.TelephonyManager
import com.asnidev.sysreadoutmonitor.data.MonitorPrefs
import com.asnidev.sysreadoutmonitor.log.Access
import com.asnidev.sysreadoutmonitor.log.ProbeReader
import com.asnidev.sysreadoutmonitor.log.StepWatch
import com.asnidev.sysreadoutmonitor.monitor.CoreTicks
import com.asnidev.sysreadoutmonitor.monitor.Parsers
import com.asnidev.sysreadoutmonitor.monitor.ShizukuBridge
import com.asnidev.sysreadoutmonitor.monitor.UsageSource
import java.io.File

/**
 * Reads the widget metrics without the page [com.asnidev.sysreadoutmonitor.page.Coordinator]:
 * only the ones asked for, each no more often than its source allows. Not thread-safe:
 * the widget service calls it from one coroutine.
 */
class MetricReader(private val context: Context) {

    private val am = context.getSystemService(ActivityManager::class.java)
    private val bm = context.getSystemService(BatteryManager::class.java)
    private val wm = context.applicationContext.getSystemService(WifiManager::class.java)
    private val tm = context.getSystemService(TelephonyManager::class.java)
    private val probe = ProbeReader(context)
    private val usage = UsageSource(context)
    private val steps = StepWatch(context)

    /** Set by the service while a Shizuku metric is in use; null otherwise. */
    @Volatile var shizuku: ShizukuBridge? = null

    private var microamps = false
    private var rx = -1L
    private var tx = -1L
    private var trafficAt = 0L
    private var ticks: Map<Int, CoreTicks>? = null

    // Slow or shell sources: the last value and when it was read.
    private val cached = HashMap<Metric, Double?>()
    private val readAt = HashMap<Metric, Long>()

    /** Starts or stops the step counter listener; call when the set of metrics changes. */
    fun watch(metrics: Set<Metric>) {
        steps.update(Metric.STEPS in metrics)
    }

    fun stop() {
        steps.update(false)
        ticks = null
    }

    /** True when [metric] can be read now; false when its access is missing (Shizuku not connected, no permission). */
    fun available(metric: Metric): Boolean = when (metric.access) {
        Access.NONE -> true
        Access.USAGE -> usage.hasAccess()
        Access.SHIZUKU -> shizuku?.ready == true
        else -> metric.access.runtimeGranted(context)
    }

    /** The current value of each of [metrics]; null where there is none. */
    suspend fun read(metrics: Set<Metric>): Map<Metric, Double?> {
        if (metrics.isEmpty()) return emptyMap()
        val battery = if (metrics.any { it in BATTERY }) context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) else null
        val traffic = if (Metric.NET_DOWN in metrics || Metric.NET_UP in metrics) traffic() else null
        val out = HashMap<Metric, Double?>()
        for (m in metrics) {
            out[m] = if (!available(m)) null else runCatching { value(m, battery, traffic) }.getOrNull()?.takeUnless { it.isNaN() }
        }
        return out
    }

    private suspend fun value(m: Metric, battery: Intent?, traffic: Pair<Double?, Double?>?): Double? = when (m) {
        Metric.BAT -> bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }?.toDouble()
        Metric.BAT_TEMP -> battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }?.div(10.0)
        Metric.BAT_MA -> milliamps()
        Metric.BAT_W -> {
            val mv = battery?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
            milliamps()?.takeIf { mv > 0 }?.let { MetricMath.watts(mv, it) }
        }
        Metric.MEM -> ActivityManager.MemoryInfo().also(am::getMemoryInfo).let { MetricMath.usedPercent(it.totalMem, it.availMem) }
        Metric.SWAP -> readText("/proc/meminfo")?.let(MetricMath::swapPercent)
        Metric.CLOCK -> MetricMath.clockPercent(probe.coreClocks(), probe.coreMaxClocks())
        Metric.STORAGE -> cadence(m, SLOW_MS) { probe.storageBytes(Environment.getDataDirectory()).let { (free, total) -> MetricMath.usedPercent(total, free) } }
        Metric.NET_DOWN -> traffic?.first
        Metric.NET_UP -> traffic?.second
        Metric.WIFI -> wifi()
        Metric.CELL -> cell()
        Metric.STEPS -> steps.today()?.toDouble()
        Metric.SCREEN -> cadence(m, SLOW_MS) { usage.today().first / 60_000.0 }
        Metric.CPU -> cadence(m, SHELL_MS) { cpu() }
        Metric.LOAD1 -> cadence(m, SHELL_MS) { shizuku?.readFile("/proc/loadavg")?.let(MetricMath::loadAverage) }
        Metric.TEMP_MAX -> cadence(m, 2 * SHELL_MS) {
            shizuku?.exec("dumpsys thermalservice")?.let { MetricMath.maxTemperature(Parsers.temperatures(it)) }
        }
    }

    private fun milliamps(): Double? {
        val raw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        if (raw == Int.MIN_VALUE) return null
        if (MetricMath.isMicroamps(raw)) microamps = true
        return MetricMath.milliamps(raw, microamps)
    }

    /** (down, up) in bytes per second since the last call. */
    private fun traffic(): Pair<Double?, Double?> {
        val now = SystemClock.elapsedRealtime()
        val r = TrafficStats.getTotalRxBytes()
        val t = TrafficStats.getTotalTxBytes()
        val ms = now - trafficAt
        val rates = if (trafficAt == 0L) null to null else MetricMath.rate(rx, r, ms) to MetricMath.rate(tx, t, ms)
        rx = r
        tx = t
        trafficAt = now
        return rates
    }

    @Suppress("DEPRECATION") // connectionInfo still gives the RSSI without location access
    private fun wifi(): Double? {
        if (!wm.isWifiEnabled) return null
        val info = wm.connectionInfo ?: return null
        if (info.networkId == -1 || info.rssi <= -127) return null
        return info.rssi.toDouble()
    }

    private fun cell(): Double? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || tm.phoneType == TelephonyManager.PHONE_TYPE_NONE) return null
        val dbm = tm.signalStrength?.cellSignalStrengths?.firstOrNull()?.dbm ?: return null
        return dbm.takeIf { it != Int.MAX_VALUE && it < 0 }?.toDouble()
    }

    private suspend fun cpu(): Double? {
        val now = Parsers.cpuTicks(shizuku?.readFile("/proc/stat") ?: return null)
        val was = ticks
        ticks = now
        return was?.let { MetricMath.cpuLoad(it, now) }
    }

    /** The value read at most every [ms]; in between, the last one. */
    private inline fun cadence(m: Metric, ms: Long, read: () -> Double?): Double? {
        val now = SystemClock.elapsedRealtime()
        val at = readAt[m]
        if (at != null && now - at < ms) return cached[m]
        return read().also {
            cached[m] = it
            readAt[m] = now
        }
    }

    private fun readText(path: String): String? = runCatching { File(path).readText() }.getOrNull()

    private companion object {
        val BATTERY = setOf(Metric.BAT_TEMP, Metric.BAT_W)
        /** Shell sources at most every 5 s (dumpsys every 10 s), as on the pages. */
        const val SHELL_MS = MonitorPrefs.SHELL_MIN_SEC * 1000L
        /** Storage and screen time change slowly and cost more to read. */
        const val SLOW_MS = 60_000L
    }
}
