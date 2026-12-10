package edu.itu.softsensors.highthree.vision

import kotlin.math.abs

/**
 * Suppresses MediaPipe's bistable thumb depth (docs/data/live_joints_check2.csv, left fist, 40.5-46.8 s): the hand
 * model sometimes snaps the whole thumb chain into a second solution, so raw thumb_ip jumps 55-64 -> 13-20 (and
 * thumb_mcp ~30 -> ~18) in one frame and stays there for ~0.5-0.7 s before snapping back.
 *
 * Works on raw thumb_mcp / thumb_ip only (finger joints pass straight through, no lag):
 * - reference = median of the last 3 accepted thumb_ip values;
 * - a frame whose thumb_ip is more than [jumpDeg] away from it is a candidate flip, and the last accepted thumb values
 *   are held while the candidate lasts;
 * - the new level is accepted once it has persisted [holdMs], or at once when the fingers are moving (a finger channel
 *   changed more than [handMoveDeg] within [handMoveWindowMs]): a thumb jump during a whole-hand movement (making a
 *   fist) is real, while a flip shows up with the fingers still.
 * Smooth thumb movement never trips the gate (each frame stays within [jumpDeg] of the reference), so only abrupt
 * thumb-only jumps are delayed, by at most [holdMs].
 * Pure Kotlin (JVM-testable).
 */
class ThumbDepthGate(
    val jumpDeg: Float = 15f,
    val holdMs: Long = 700L,
    val handMoveDeg: Float = 15f,
    val handMoveWindowMs: Long = 300L,
) {
    private val history = ArrayDeque<Float>()
    private var held: Pair<Float, Float>? = null
    private var candidateSinceMs: Long = -1L
    private val fingerHist = ArrayDeque<Pair<Long, FloatArray>>()

    /** True while the last frame was held (diagnostics / tests). */
    var holding: Boolean = false
        private set

    fun reset() {
        history.clear(); held = null; candidateSinceMs = -1L; fingerHist.clear(); holding = false
    }

    /** Returns [raw] with thumb_mcp/thumb_ip possibly replaced by the held values. Other joints are untouched. */
    fun filter(raw: Map<String, Float>, tMs: Long): Map<String, Float> {
        val mcp = raw[MCP]; val ip = raw[IP]
        if (mcp == null || ip == null || mcp.isNaN() || ip.isNaN()) return raw
        val moving = fingersMoving(raw, tMs)
        val ref = if (history.isEmpty()) null else history.sorted()[history.size / 2]
        val accept = when {
            held == null || ref == null -> true
            abs(ip - ref) <= jumpDeg -> true
            moving -> true
            else -> {
                if (candidateSinceMs < 0) candidateSinceMs = tMs
                if (tMs - candidateSinceMs >= holdMs) { history.clear(); true } else false
            }
        }
        holding = !accept
        if (!accept) {
            val h = held!!
            return LinkedHashMap(raw).apply { put(MCP, h.first); put(IP, h.second) }
        }
        candidateSinceMs = -1L
        held = mcp to ip
        history.addLast(ip); while (history.size > 3) history.removeFirst()
        return raw
    }

    private fun fingersMoving(raw: Map<String, Float>, tMs: Long): Boolean {
        val ch = FloatArray(FINGERS.size) { k ->
            val js = FINGERS[k].map { raw[it] ?: Float.NaN }
            js.sum() / js.size
        }
        if (ch.any { it.isNaN() }) return false
        fingerHist.addLast(tMs to ch)
        while (fingerHist.isNotEmpty() && tMs - fingerHist.first().first > handMoveWindowMs) fingerHist.removeFirst()
        for (k in ch.indices) {
            var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
            for ((_, a) in fingerHist) { if (a[k] < lo) lo = a[k]; if (a[k] > hi) hi = a[k] }
            if (hi - lo > handMoveDeg) return true
        }
        return false
    }

    companion object {
        const val MCP = "thumb_mcp"
        const val IP = "thumb_ip"
        private val FINGERS = listOf("index", "middle", "ring", "pinky").map { f -> listOf("${f}_mcp", "${f}_pip", "${f}_dip") }
    }
}
