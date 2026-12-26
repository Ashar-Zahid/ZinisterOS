package os.zinister.spatial.metrics

import kotlin.math.ceil

/** Frame pacing summary for a measured window. All values come from timestamps on the render thread. */
data class FrameStats(
    val frames: Int,
    val durationMs: Double,
    val fps: Double,
    val avgMs: Double,
    val p95Ms: Double,
    val maxMs: Double,
    val delayedFrames: Int,
    val delayedPercent: Double,
) {
    companion object {
        val EMPTY = FrameStats(0, 0.0, 0.0, 0.0, 0.0, 0.0, 0, 0.0)
    }
}

/**
 * Fixed-size rolling window of frame intervals.
 * [delayedThresholdMs] is the frame time above which a frame counts as delayed.
 * A value of 0 disables delayed-frame counting.
 */
class FrameStatsWindow(
    private val capacity: Int = 600,
    private val delayedThresholdMs: Double = 0.0,
) {
    private val intervalsMs = DoubleArray(capacity)
    private val lateFlags = BooleanArray(capacity)
    private var count = 0
    private var writeIndex = 0
    private var lastTimestampNs = 0L
    private var hasLast = false

    fun reset() {
        count = 0
        writeIndex = 0
        lastTimestampNs = 0L
        hasLast = false
    }

    fun addFrame(timestampNs: Long) {
        if (!hasLast) {
            lastTimestampNs = timestampNs
            hasLast = true
            return
        }
        val deltaMs = (timestampNs - lastTimestampNs) / 1_000_000.0
        lastTimestampNs = timestampNs
        if (deltaMs <= 0.0) return
        intervalsMs[writeIndex] = deltaMs
        lateFlags[writeIndex] = delayedThresholdMs > 0.0 && deltaMs > delayedThresholdMs
        writeIndex = (writeIndex + 1) % capacity
        if (count < capacity) count++
    }

    fun snapshot(): FrameStats {
        if (count == 0) return FrameStats.EMPTY
        val copy = DoubleArray(count)
        var delayed = 0
        var total = 0.0
        var max = 0.0
        for (i in 0 until count) {
            val value = intervalsMs[i]
            copy[i] = value
            total += value
            if (value > max) max = value
            if (lateFlags[i]) delayed++
        }
        copy.sort()
        val p95Index = (ceil(copy.size * 0.95).toInt() - 1).coerceIn(0, copy.size - 1)
        val avg = total / count
        return FrameStats(
            frames = count,
            durationMs = total,
            fps = if (avg > 0.0) 1000.0 / avg else 0.0,
            avgMs = avg,
            p95Ms = copy[p95Index],
            maxMs = max,
            delayedFrames = delayed,
            delayedPercent = delayed * 100.0 / count,
        )
    }
}
