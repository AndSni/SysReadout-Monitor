package com.asnidev.sysreadoutmonitor.widget

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files

class HistoryTest {

    private val t0 = 29_000_000L // an epoch minute (2025)

    private fun FloatArray.nanAt() = indices.filter { this[it].isNaN() }

    @Test
    fun samplesInOneMinuteAreAveraged() {
        val r = MinuteRing()
        r.record(t0, 10.0)
        r.record(t0, 20.0)
        r.record(t0, 30.0)
        assertEquals(20f, r.series(t0, 1)[0], 1e-4f)
    }

    @Test
    fun missedMinutesAreGaps() {
        val r = MinuteRing()
        r.record(t0, 1.0)
        r.record(t0 + 3, 4.0)
        val s = r.series(t0 + 3, 4)
        assertEquals(1f, s[0])
        assertEquals(listOf(1, 2), s.nanAt())
        assertEquals(4f, s[3])
    }

    @Test
    fun minutesAfterTheLastSampleAreGaps() {
        val r = MinuteRing()
        r.record(t0, 5.0)
        val s = r.series(t0 + 2, 3)
        assertEquals(5f, s[0])
        assertEquals(listOf(1, 2), s.nanAt())
    }

    @Test
    fun keeps24HoursAndForgetsOlder() {
        val r = MinuteRing()
        for (m in 0 until MinuteRing.SIZE + 10) r.record(t0 + m, m.toDouble())
        val now = t0 + MinuteRing.SIZE + 9
        val s = r.series(now, MinuteRing.SIZE + 5)
        // The 5 points older than 24 h are gone; the 1440 newest are there.
        assertEquals(listOf(0, 1, 2, 3, 4), s.nanAt())
        assertEquals((MinuteRing.SIZE + 9).toFloat(), s.last())
        assertEquals(10f, s[5])
    }

    @Test
    fun aLongPauseClearsEverything() {
        val r = MinuteRing()
        r.record(t0, 1.0)
        r.record(t0 + 2 * MinuteRing.SIZE, 2.0)
        val s = r.series(t0 + 2 * MinuteRing.SIZE, MinuteRing.SIZE)
        assertEquals(MinuteRing.SIZE - 1, s.nanAt().size)
        assertEquals(2f, s.last())
    }

    @Test
    fun clockGoingBackTurnsTheFutureIntoAGap() {
        val r = MinuteRing()
        for (m in 0..10) r.record(t0 + m, 7.0)
        r.record(t0 + 5, 9.0)
        val s = r.series(t0 + 10, 11)
        assertEquals(9f, s[5])
        assertEquals(listOf(6, 7, 8, 9, 10), s.nanAt())
    }

    @Test
    fun nanSamplesAreIgnored() {
        val r = MinuteRing()
        r.record(t0, Double.NaN)
        assertEquals(-1L, r.last)
    }

    @Test
    fun writesAndReadsBack() {
        val r = MinuteRing()
        r.record(t0, 1.5)
        r.record(t0 + 2, 3.5)
        val bytes = ByteArrayOutputStream().also(r::write).toByteArray()
        // 4 + 4 + 8 bytes of header, then one float per minute: about 6 KB.
        assertEquals(16 + 4 * MinuteRing.SIZE, bytes.size)
        val back = MinuteRing()
        assertTrue(back.read(ByteArrayInputStream(bytes)))
        assertEquals(t0 + 2, back.last)
        assertArrayEquals(r.series(t0 + 2, 3), back.series(t0 + 2, 3), 0f)
    }

    @Test
    fun brokenFilesGiveAnEmptyRing() {
        val r = MinuteRing()
        assertFalse(r.read(ByteArrayInputStream(byteArrayOf(1, 2, 3))))
        assertEquals(-1L, r.last)
        val good = ByteArrayOutputStream().also { MinuteRing().apply { record(t0, 1.0) }.write(it) }.toByteArray()
        assertFalse(r.read(ByteArrayInputStream(good.copyOf(100)))) // cut short
        assertEquals(-1L, r.last)
        assertTrue(r.series(t0, 5).all { it.isNaN() })
    }

    @Test
    fun recentRingBucketsAndGaps() {
        val r = RecentRing(capacity = 8)
        r.add(1_000, 1.0)
        r.add(2_000, 3.0) // same 5 s bucket as 1_000: averaged
        r.add(11_000, 5.0)
        val b = r.buckets(now = 15_000, buckets = 3, bucketMs = 5_000) // (0, 5], (5, 10], (10, 15]
        assertEquals(2f, b[0], 1e-4f)
        assertTrue(b[1].isNaN())
        assertEquals(5f, b[2], 1e-4f)
    }

    @Test
    fun recentRingKeepsOnlyTheNewest() {
        val r = RecentRing(capacity = 3)
        for (i in 1..5) r.add(i * 1_000L, i.toDouble())
        assertEquals(3, r.size)
        val b = r.buckets(now = 5_000, buckets = 5, bucketMs = 1_000)
        assertEquals(listOf(0, 1), b.nanAt())
        assertEquals(5f, b[4])
    }

    @Test
    fun historySavesAndLoadsItsFiles() {
        val dir = Files.createTempDirectory("history").toFile()
        try {
            val now = t0 * 60_000
            val h = History(dir)
            h.record(now, 1_000, mapOf(Metric.BAT to 74.0, Metric.MEM to null))
            h.save()
            assertTrue(dir.resolve("bat.bin").isFile)
            assertFalse(dir.resolve("mem.bin").exists())
            val again = History(dir)
            assertEquals(74f, again.minutes(Metric.BAT, now, 1)[0])
            // The short ring is memory only.
            assertTrue(again.recent(Metric.BAT, 1_000, 3, 5_000).all { it.isNaN() })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aPendingClearWinsOverTheLastSave() {
        val dir = Files.createTempDirectory("history").toFile()
        try {
            val now = t0 * 60_000
            val pending = PendingClear()
            val h = History(dir)
            h.record(now, 1_000, mapOf(Metric.BAT to 74.0))
            // Nothing pending: a normal save.
            h.saveOrClear(pending)
            assertTrue(dir.resolve("bat.bin").isFile)
            // The service stops before its queued clear ran: its end clears instead of saving the old rings.
            pending.request()
            h.saveOrClear(pending)
            assertFalse(dir.resolve("bat.bin").exists())
            assertTrue(h.minutes(Metric.BAT, now, 1).all { it.isNaN() })
            // Taken once: the queued clear that never ran, or a second taker, finds nothing.
            assertFalse(pending.take())
            pending.request()
            assertTrue(pending.take())
            assertFalse(pending.take())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun clearDeletesTheFilesAndEmptiesTheRings() {
        val dir = Files.createTempDirectory("history").toFile()
        try {
            val now = t0 * 60_000
            val h = History(dir)
            h.record(now, 1_000, mapOf(Metric.BAT to 74.0, Metric.MEM to 50.0))
            h.save()
            dir.resolve("cpu.tmp").writeText("half written")
            dir.resolve("other.txt").writeText("not ours")
            assertTrue(h.sizeOnDisk() > 0)
            h.clear()
            assertFalse(dir.resolve("bat.bin").exists())
            assertFalse(dir.resolve("mem.bin").exists())
            assertFalse(dir.resolve("cpu.tmp").exists())
            assertTrue(dir.resolve("other.txt").exists())
            assertEquals(0L, h.sizeOnDisk())
            // In memory too: nothing to read back, and a save writes nothing old.
            assertTrue(h.minutes(Metric.BAT, now, 1).all { it.isNaN() })
            assertTrue(h.recent(Metric.BAT, 1_000, 3, 5_000).all { it.isNaN() })
            h.save()
            assertFalse(dir.resolve("bat.bin").exists())
            assertTrue(History(dir).minutes(Metric.BAT, now, 1).all { it.isNaN() })
            // A missing folder is no error.
            History(dir.resolve("none")).clear()
        } finally {
            dir.deleteRecursively()
        }
    }
}
