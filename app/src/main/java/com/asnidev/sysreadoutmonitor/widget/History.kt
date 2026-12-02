package com.asnidev.sysreadoutmonitor.widget

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 24 hours of one metric at one point per minute. Slot = epoch minute mod [SIZE];
 * NaN is a gap (no sample in that minute: the phone slept, or the service was off).
 * Samples within one minute are averaged.
 */
class MinuteRing {
    private val values = FloatArray(SIZE) { Float.NaN }
    /** Epoch minute of the newest slot written; -1 when empty. */
    var last = -1L
        private set
    private var count = 0

    fun record(minute: Long, value: Double) {
        if (value.isNaN() || minute < 0) return
        when {
            last < 0 || minute - last >= SIZE || last - minute >= SIZE -> {
                values.fill(Float.NaN)
                last = minute
                count = 0
            }
            minute > last -> {
                for (m in last + 1 until minute) values[slot(m)] = Float.NaN
                last = minute
                count = 0
            }
            minute < last -> {
                // The clock went back: what lies after it is no longer the past, so it becomes a gap.
                for (m in minute + 1..last) values[slot(m)] = Float.NaN
                last = minute
                count = 0
            }
        }
        val i = slot(minute)
        values[i] = if (count == 0 || values[i].isNaN()) value.toFloat() else ((values[i] * count + value) / (count + 1)).toFloat()
        count++
    }

    /** The [minutes] minutes up to and including [now], oldest first; NaN where nothing was recorded. */
    fun series(now: Long, minutes: Int): FloatArray = FloatArray(minutes) { i ->
        val m = now - (minutes - 1 - i)
        if (last < 0 || m > last || last - m >= SIZE || m < 0) Float.NaN else values[slot(m)]
    }

    fun write(out: OutputStream) {
        val d = DataOutputStream(out)
        d.writeInt(MAGIC)
        d.writeInt(SIZE)
        d.writeLong(last)
        values.forEach(d::writeFloat)
        d.flush()
    }

    /** Reads what [write] wrote; anything else leaves the ring empty and returns false. */
    fun read(input: InputStream): Boolean {
        values.fill(Float.NaN)
        last = -1
        count = 0
        return try {
            val d = DataInputStream(input)
            if (d.readInt() != MAGIC || d.readInt() != SIZE) return false
            val at = d.readLong()
            val read = FloatArray(SIZE) { d.readFloat() }
            read.copyInto(values)
            last = at
            count = 1
            true
        } catch (_: IOException) {
            values.fill(Float.NaN)
            last = -1
            false
        }
    }

    private fun slot(minute: Long) = Math.floorMod(minute, SIZE.toLong()).toInt()

    companion object {
        const val SIZE = 1440
        private const val MAGIC = 0x53524d48 // "SRMH"
    }
}

/**
 * The last minutes of one metric at the screen-on interval, in memory only, for the
 * 15-minute graph. Times are milliseconds on one clock (elapsedRealtime).
 */
class RecentRing(private val capacity: Int = 512) {
    private val times = LongArray(capacity)
    private val values = FloatArray(capacity)
    private var start = 0
    var size = 0
        private set

    fun add(at: Long, value: Double) {
        if (value.isNaN()) return
        if (size > 0 && at < times[(start + size - 1) % capacity]) clear()
        val i = (start + size) % capacity
        times[i] = at
        values[i] = value.toFloat()
        if (size < capacity) size++ else start = (start + 1) % capacity
    }

    fun clear() {
        start = 0
        size = 0
    }

    /**
     * The window ([now] - [buckets] × [bucketMs], [now]] in equal buckets, oldest first:
     * each bucket the average of its samples, NaN when it has none.
     */
    fun buckets(now: Long, buckets: Int, bucketMs: Long): FloatArray {
        val sums = DoubleArray(buckets)
        val counts = IntArray(buckets)
        val from = now - buckets * bucketMs
        for (k in 0 until size) {
            val i = (start + k) % capacity
            val t = times[i]
            if (t <= from || t > now) continue
            val b = ((t - from - 1) / bucketMs).toInt().coerceIn(0, buckets - 1)
            sums[b] += values[i].toDouble()
            counts[b]++
        }
        return FloatArray(buckets) { if (counts[it] == 0) Float.NaN else (sums[it] / counts[it]).toFloat() }
    }
}

/**
 * A "Delete history" for the thread that owns a [History] (the service's). Set from any thread;
 * the owner takes it before it saves, so a queued delete is never overwritten by a last save.
 */
class PendingClear {
    private val flag = AtomicBoolean(false)

    fun request() = flag.set(true)

    /** True once per request: the caller then clears. */
    fun take(): Boolean = flag.getAndSet(false)
}

/**
 * The history of every metric in use, kept on the phone only: `history/<metric>.bin`
 * in the app's files (about 6 KB each, excluded from backups). Nothing is sent anywhere.
 */
class History(private val dir: File) {
    private val minutes = HashMap<Metric, MinuteRing>()
    private val recent = HashMap<Metric, RecentRing>()

    fun record(epochMs: Long, elapsedMs: Long, values: Map<Metric, Double?>) {
        val minute = Math.floorDiv(epochMs, 60_000L)
        values.forEach { (m, v) ->
            if (v == null || v.isNaN()) return@forEach
            ring(m).record(minute, v)
            recent.getOrPut(m) { RecentRing() }.add(elapsedMs, v)
        }
    }

    /** The last [window] minutes at one point per minute, oldest first. */
    fun minutes(m: Metric, epochMs: Long, window: Int): FloatArray =
        ring(m).series(Math.floorDiv(epochMs, 60_000L), window)

    /** The last [buckets] × [bucketMs] from memory, oldest first. */
    fun recent(m: Metric, elapsedMs: Long, buckets: Int, bucketMs: Long): FloatArray =
        (recent[m] ?: RecentRing()).buckets(elapsedMs, buckets, bucketMs)

    private fun ring(m: Metric): MinuteRing = minutes.getOrPut(m) {
        MinuteRing().also { r -> runCatching { file(m).takeIf(File::isFile)?.inputStream()?.buffered()?.use(r::read) } }
    }

    /** Writes every ring in use; a file is replaced only once its new copy is complete. */
    fun save() {
        if (minutes.isEmpty()) return
        runCatching { dir.mkdirs() }
        minutes.forEach { (m, ring) ->
            if (ring.last < 0) return@forEach
            val tmp = File(dir, "${m.id}.tmp")
            runCatching {
                tmp.outputStream().buffered().use(ring::write)
                if (!tmp.renameTo(file(m))) tmp.delete()
            }.onFailure { tmp.delete() }
        }
    }

    /**
     * "Delete history": every ring empty, in memory and on disk (the `.bin` files and any
     * half-written `.tmp`). Rings are read again only for new samples, so nothing comes back.
     */
    fun clear() {
        minutes.clear()
        recent.clear()
        dir.listFiles()?.forEach { f -> if (f.name.endsWith(".bin") || f.name.endsWith(".tmp")) runCatching { f.delete() } }
    }

    /** Saves, or clears instead when a delete is pending: a stopping service never writes old rings back. */
    fun saveOrClear(pending: PendingClear) {
        if (pending.take()) clear() else save()
    }

    /** Bytes on disk, for "History: 24 hours, 12 KB". */
    fun sizeOnDisk(): Long = dir.listFiles()?.filter { it.name.endsWith(".bin") }?.sumOf { it.length() } ?: 0L

    private fun file(m: Metric) = File(dir, "${m.id}.bin")
}
