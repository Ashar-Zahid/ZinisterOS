package os.zinister.spatial.metrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameStatsWindowTest {

    private fun frameTimesMs(vararg values: Int): LongArray {
        val out = LongArray(values.size + 1)
        var total = 0L
        out[0] = 0L
        values.forEachIndexed { index, ms ->
            total += ms
            out[index + 1] = total * 1_000_000L
        }
        return out
    }

    @Test
    fun computesAverageFpsAndPercentile() {
        val window = FrameStatsWindow(capacity = 16, delayedThresholdMs = 20.0)
        for (ts in frameTimesMs(0, 16, 16, 16, 16)) window.addFrame(ts)
        val stats = window.snapshot()
        assertEquals(4, stats.frames)
        assertEquals(16.0, stats.avgMs, 0.0001)
        assertEquals(62.5, stats.fps, 0.0001)
        assertEquals(16.0, stats.p95Ms, 0.0001)
        assertEquals(16.0, stats.maxMs, 0.0001)
        assertEquals(0, stats.delayedFrames)
        assertEquals(0.0, stats.delayedPercent, 0.0001)
    }

    @Test
    fun flagsDelayedFramesAboveThreshold() {
        val window = FrameStatsWindow(capacity = 8, delayedThresholdMs = 20.0)
        for (ts in frameTimesMs(0, 16, 16, 40, 16)) window.addFrame(ts)
        val stats = window.snapshot()
        assertEquals(4, stats.frames)
        assertEquals(1, stats.delayedFrames)
        assertEquals(25.0, stats.delayedPercent, 0.0001)
        assertEquals(40.0, stats.maxMs, 0.0001)
    }

    @Test
    fun p95UsesUpperTailOfSortedIntervals() {
        val window = FrameStatsWindow(capacity = 32, delayedThresholdMs = 0.0)
        val values = IntArray(20) { it + 1 }
        for (ts in frameTimesMs(*values)) window.addFrame(ts)
        val stats = window.snapshot()
        assertEquals(20, stats.frames)
        assertEquals(10.5, stats.avgMs, 0.0001)
        assertEquals(1000.0 / 10.5, stats.fps, 0.0001)
        assertEquals(19.0, stats.p95Ms, 0.0001)
        assertEquals(20.0, stats.maxMs, 0.0001)
    }

    @Test
    fun keepsOnlyRecentSamplesWhenFull() {
        val window = FrameStatsWindow(capacity = 3, delayedThresholdMs = 0.0)
        for (ts in frameTimesMs(0, 10, 20, 30, 40)) window.addFrame(ts)
        val stats = window.snapshot()
        assertEquals(3, stats.frames)
        assertEquals(30.0, stats.avgMs, 0.0001)
        assertEquals(40.0, stats.maxMs, 0.0001)
        assertEquals(33.333333, stats.fps, 0.001)
    }

    @Test
    fun resetClearsWindow() {
        val window = FrameStatsWindow(capacity = 4, delayedThresholdMs = 20.0)
        for (ts in frameTimesMs(0, 16, 16)) window.addFrame(ts)
        window.reset()
        assertTrue(window.snapshot() == FrameStats.EMPTY)
        window.addFrame(5_000_000_000L)
        assertTrue(window.snapshot() == FrameStats.EMPTY)
    }
}
