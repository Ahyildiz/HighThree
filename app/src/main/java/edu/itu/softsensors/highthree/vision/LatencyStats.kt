package edu.itu.softsensors.highthree.vision

import kotlin.math.ceil

/** Bounded sample collector for avg / p95 timings (thread-safe, pure Kotlin). */
class LatencyStats(private val capacity: Int = 4000) {
    private val samples = ArrayDeque<Float>()

    @Synchronized fun add(v: Float) {
        if (v.isNaN()) return
        samples.addLast(v)
        if (samples.size > capacity) samples.removeFirst()
    }

    @Synchronized fun clear() = samples.clear()
    @Synchronized fun count() = samples.size
    @Synchronized fun avg(): Float = if (samples.isEmpty()) 0f else samples.average().toFloat()

    @Synchronized fun percentile(p: Double): Float {
        if (samples.isEmpty()) return 0f
        val sorted = samples.sorted()
        val rank = ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    fun p95() = percentile(95.0)
    fun summary(): String = "%.1f/%.1f (n=%d)".format(avg(), p95(), count())
}

/** Rate (events per second) over a sliding window of the last [window] event times. */
class RateMeter(private val window: Int = 30) {
    private val times = ArrayDeque<Long>()

    @Synchronized fun tick(nowMs: Long) {
        times.addLast(nowMs)
        if (times.size > window) times.removeFirst()
    }

    @Synchronized fun rate(): Float {
        if (times.size < 2) return 0f
        val span = times.last() - times.first()
        return if (span <= 0) 0f else (times.size - 1) * 1000f / span
    }

    @Synchronized fun clear() = times.clear()
}
