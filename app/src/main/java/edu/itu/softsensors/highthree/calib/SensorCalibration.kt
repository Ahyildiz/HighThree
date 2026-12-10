package edu.itu.softsensors.highthree.calib

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.sqrt

/*
 * Wearable demo · Squat: two-pose calibration of the textile capacitive leg sleeve (knee + hip sensor,
 * pF) against the camera reference angle. Pure Kotlin (no Android imports) so it is JVM-testable; the same rules are
 * implemented in web/js/squat.js and in web_src/build_squat.py (reference run stored in squat.json).
 *
 * Capture rule: a pose is captured when the reference angles are inside the pose's gate and both pF signals stay
 * within their steady range (pF max - min <= steady_frac x expected span) for hold_ms; the captured values are the
 * per-sensor medians over that window (like HandCalibration.captureMedian). Calibration = two-point linear map
 * pF -> degrees per joint (stand pF -> stand angle, squat pF -> squat angle), clamped like the hand calibration
 * (-10 .. anatomical deep squat + 15). A squat - stand span below min_span_frac of the expected span is implausible.
 */

val SQUAT_JOINTS = listOf("knee", "hip")

// ---------------------------------------------------------------- squat.json (web_src/build_squat.py)
@Serializable
data class SquatGate(
    @SerialName("knee_max") val kneeMax: Float? = null, @SerialName("hip_max") val hipMax: Float? = null,
    @SerialName("knee_min") val kneeMin: Float? = null, @SerialName("hip_min") val hipMin: Float? = null,
)

@Serializable
data class SquatExpected(
    @SerialName("stand_pf") val standPf: Float, @SerialName("squat_pf") val squatPf: Float,
    @SerialName("span_pf") val spanPf: Float, @SerialName("steady_pf") val steadyPf: Float,
)

@Serializable
data class SquatClamp(val min: Float = -10f, @SerialName("knee_max") val kneeMax: Float = 155f, @SerialName("hip_max") val hipMax: Float = 140f) {
    fun max(joint: String) = if (joint == "knee") kneeMax else hipMax
}

@Serializable
data class SquatCalibConfig(
    @SerialName("hold_ms") val holdMs: Long = 1500,
    @SerialName("stand_gate") val standGate: SquatGate = SquatGate(kneeMax = 50f, hipMax = 50f),
    @SerialName("squat_gate") val squatGate: SquatGate = SquatGate(kneeMin = 90f, hipMin = 90f),
    @SerialName("steady_frac") val steadyFrac: Float = 0.15f,
    @SerialName("min_span_frac") val minSpanFrac: Float = 0.5f,
    val clamp: SquatClamp = SquatClamp(),
    val expected: Map<String, SquatExpected> = emptyMap(),
) {
    fun steadyPf(joint: String) = abs(expected[joint]?.spanPf ?: 0f) * steadyFrac
}

@Serializable
data class SquatAlignment(@SerialName("offset_s") val offsetS: Float = 0f, @SerialName("r_knee") val rKnee: Float = 0f, @SerialName("r_hip") val rHip: Float = 0f)

@Serializable
data class SquatVideoMeta(val file: String = "squat.mp4", val w: Int = 0, val h: Int = 0, val fps: Double = 30.0, val frames: Int = 0)

@Serializable
data class SquatMeta(
    val title: String = "", val participant: String = "", val source: String = "",
    val alignment: SquatAlignment = SquatAlignment(), val video: SquatVideoMeta = SquatVideoMeta(),
    val calibration: SquatCalibConfig = SquatCalibConfig(),
)

@Serializable
data class SquatPoint(val x: List<Float?>, val y: List<Float?>)

@Serializable
data class SquatData(
    val meta: SquatMeta,
    val n: Int,
    val t: List<Float>,
    @SerialName("knee_pf") val kneePf: List<Float?>, @SerialName("hip_pf") val hipPf: List<Float?>,
    @SerialName("knee_deg_video") val kneeRef: List<Float?>, @SerialName("hip_deg_video") val hipRef: List<Float?>,
    @SerialName("knee_deg_mp") val kneeMp: List<Float?>, @SerialName("hip_deg_mp") val hipMp: List<Float?>,
    val pts: Map<String, SquatPoint> = emptyMap(),
) {
    fun pf(joint: String, i: Int) = (if (joint == "knee") kneePf else hipPf)[i]
    fun ref(joint: String, i: Int) = (if (joint == "knee") kneeRef else hipRef)[i]
    fun mp(joint: String, i: Int) = (if (joint == "knee") kneeMp else hipMp)[i]
    fun tMs(i: Int) = Math.round(t[i] * 1000.0)
    /** Sample index shown at video position [ms] (frame i covers [t_i, t_i+1)). */
    fun indexAt(ms: Long): Int {
        val i = (ms / 1000.0 * meta.video.fps).toInt()
        return i.coerceIn(0, n - 1)
    }
    fun pfAt(i: Int) = SQUAT_JOINTS.mapNotNull { j -> pf(j, i)?.let { j to it } }.toMap()
    fun refAt(i: Int) = SQUAT_JOINTS.mapNotNull { j -> ref(j, i)?.let { j to it } }.toMap()

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }
        fun parse(text: String): SquatData = JSON.decodeFromString(serializer(), text)
    }
}

// ---------------------------------------------------------------- maths
/** One joint's two-point map: pF -> degrees. */
data class SensorCal(val standPf: Float, val standDeg: Float, val squatPf: Float, val squatDeg: Float, val clampMin: Float, val clampMax: Float) {
    fun degrees(pf: Float): Float {
        val span = squatPf - standPf
        val v = if (abs(span) < 1e-3f) standDeg else standDeg + (pf - standPf) / span * (squatDeg - standDeg)
        return v.coerceIn(clampMin, clampMax)
    }
}

enum class SquatPose(val id: String, val label: String) { STAND("stand", "Stand upright"), SQUAT("squat", "Deep squat") }

data class SensorCapture(val pose: SquatPose, val tMs: Long, val pf: Map<String, Float>, val deg: Map<String, Float>, val samples: Int)

data class SpanCheck(val joint: String, val spanPf: Float, val expectedPf: Float, val fraction: Float, val plausible: Boolean)

data class FitStats(val r: Float, val mae: Float, val n: Int)

object SensorCalibration {
    fun median(v: List<Float>): Float {
        val s = v.filter { it.isFinite() }.sorted()
        require(s.isNotEmpty()) { "median of nothing" }
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2f
    }

    fun calibrate(stand: SensorCapture, squat: SensorCapture, clamp: SquatClamp): Map<String, SensorCal> =
        SQUAT_JOINTS.associateWith { j -> SensorCal(stand.pf.getValue(j), stand.deg.getValue(j), squat.pf.getValue(j), squat.deg.getValue(j), clamp.min, clamp.max(j)) }

    /** Squat - stand span vs the expected span (same sign, >= [minFrac] of it). */
    fun spanCheck(joint: String, standPf: Float, squatPf: Float, expectedSpan: Float, minFrac: Float): SpanCheck {
        val span = squatPf - standPf
        val frac = if (abs(expectedSpan) < 1e-6f) 0f else span / expectedSpan
        return SpanCheck(joint, span, expectedSpan, frac, frac >= minFrac)
    }

    /** Pearson r and mean absolute error over the samples where both are present. */
    fun fit(a: List<Float?>, b: List<Float?>): FitStats {
        val pairs = a.indices.mapNotNull { i -> val x = a[i]; val y = b.getOrNull(i); if (x != null && y != null && x.isFinite() && y.isFinite()) x.toDouble() to y.toDouble() else null }
        if (pairs.size < 3) return FitStats(Float.NaN, Float.NaN, pairs.size)
        val mx = pairs.sumOf { it.first } / pairs.size; val my = pairs.sumOf { it.second } / pairs.size
        var sxy = 0.0; var sxx = 0.0; var syy = 0.0; var sae = 0.0
        for ((x, y) in pairs) { sxy += (x - mx) * (y - my); sxx += (x - mx) * (x - mx); syy += (y - my) * (y - my); sae += abs(x - y) }
        return FitStats((sxy / sqrt(sxx * syy)).toFloat(), (sae / pairs.size).toFloat(), pairs.size)
    }

    /** Calibrated sensor angle for every sample of [d] (null where the sensor is missing). */
    fun series(d: SquatData, joint: String, cal: SensorCal): List<Float?> = (0 until d.n).map { i -> d.pf(joint, i)?.let(cal::degrees) }
}

// ---------------------------------------------------------------- state machine
sealed class SquatState {
    /** [holdProgress] 0..1 of the steady in-pose hold; [steadiness] per joint 0..1 (1 = pF range over the last hold window is 0). */
    data class Capturing(val pose: SquatPose, val holdProgress: Float, val inPose: Boolean, val steadiness: Map<String, Float>, val retry: Boolean = false) : SquatState()
    data class Warning(val checks: List<SpanCheck>, val stand: SensorCapture, val squat: SensorCapture, val atMs: Long) : SquatState() {
        val bad get() = checks.filter { !it.plausible }
    }
    data class Done(val cal: Map<String, SensorCal>, val stand: SensorCapture, val squat: SensorCapture, val checks: List<SpanCheck>) : SquatState()
}

data class SquatEvent(val tMs: Long, val type: String, val text: String)

/**
 * Feed [update] with each sample in order (data time tMs, pF and reference angles per joint). Stand is captured
 * first, then the deep squat; after both the span is checked ([SquatState.Warning] if implausible, [retrySquat]
 * re-captures only the squat). Time going backwards (video loop / seek) drops the current hold.
 */
class SquatCalibrator(val cfg: SquatCalibConfig) {
    var state: SquatState = SquatState.Capturing(SquatPose.STAND, 0f, false, SQUAT_JOINTS.associateWith { 0f }); private set
    var stand: SensorCapture? = null; private set
    var squat: SensorCapture? = null; private set
    private val events = ArrayList<SquatEvent>()
    val eventLog: List<SquatEvent> get() = events.toList()
    private val hold = ArrayDeque<Triple<Long, Map<String, Float>, Map<String, Float>>>()   // in-pose, steady samples
    private val recent = ArrayDeque<Pair<Long, Map<String, Float>>>()                       // last hold_ms of pF (any pose)
    private var lastT = Long.MIN_VALUE

    fun start(wallMs: Long = 0L) {
        stand = null; squat = null; events.clear(); hold.clear(); recent.clear(); lastT = Long.MIN_VALUE
        events += SquatEvent(wallMs, "START", "Squat calibration started (textile leg sleeve, 2 sensors)")
        state = SquatState.Capturing(SquatPose.STAND, 0f, false, SQUAT_JOINTS.associateWith { 0f })
    }

    fun inGate(pose: SquatPose, ref: Map<String, Float>): Boolean {
        val k = ref["knee"] ?: return false; val h = ref["hip"] ?: return false
        return when (pose) {
            SquatPose.STAND -> k < (cfg.standGate.kneeMax ?: 50f) && h < (cfg.standGate.hipMax ?: 50f)
            SquatPose.SQUAT -> k > (cfg.squatGate.kneeMin ?: 90f) && h > (cfg.squatGate.hipMin ?: 90f)
        }
    }

    private fun range(joint: String, it: Iterable<Map<String, Float>>): Float {
        var lo = Float.POSITIVE_INFINITY; var hi = Float.NEGATIVE_INFINITY
        for (m in it) { val v = m[joint] ?: continue; if (v < lo) lo = v; if (v > hi) hi = v }
        return if (hi >= lo) hi - lo else 0f
    }

    fun update(tMs: Long, pf: Map<String, Float>, ref: Map<String, Float>, wallMs: Long = tMs): SquatState {
        val s = state as? SquatState.Capturing ?: return state
        if (tMs < lastT) { hold.clear(); recent.clear() }   // loop / seek back
        lastT = tMs
        recent.addLast(tMs to pf)
        while (recent.isNotEmpty() && tMs - recent.first().first > cfg.holdMs) recent.removeFirst()
        val steadiness = SQUAT_JOINTS.associateWith { j ->
            val thr = cfg.steadyPf(j)
            if (thr <= 0f) 0f else (1f - range(j, recent.map { it.second }) / thr).coerceIn(0f, 1f)
        }
        val inPose = inGate(s.pose, ref) && SQUAT_JOINTS.all { pf[it] != null }
        if (!inPose) {
            hold.clear()
            state = s.copy(holdProgress = 0f, inPose = false, steadiness = steadiness)
            return state
        }
        hold.addLast(Triple(tMs, pf, ref))
        while (hold.size > 1 && SQUAT_JOINTS.any { j -> range(j, hold.map { it.second }) > cfg.steadyPf(j) }) hold.removeFirst()
        val dur = hold.last().first - hold.first().first
        if (dur < cfg.holdMs) {
            state = s.copy(holdProgress = (dur.toFloat() / cfg.holdMs).coerceIn(0f, 1f), inPose = true, steadiness = steadiness)
            return state
        }
        // captured: medians over the hold window
        val cap = SensorCapture(
            s.pose, tMs,
            SQUAT_JOINTS.associateWith { j -> SensorCalibration.median(hold.mapNotNull { it.second[j] }) },
            SQUAT_JOINTS.associateWith { j -> SensorCalibration.median(hold.mapNotNull { it.third[j] }) },
            hold.size,
        )
        hold.clear()
        events += SquatEvent(wallMs, "CAPTURED", "${s.pose.label} captured: " +
            SQUAT_JOINTS.joinToString(", ") { j -> "%s %.0f pF = %.0f°".format(j, cap.pf.getValue(j), cap.deg.getValue(j)) })
        if (s.pose == SquatPose.STAND) {
            stand = cap
            state = SquatState.Capturing(SquatPose.SQUAT, 0f, false, steadiness)
            return state
        }
        squat = cap
        val st = stand!!
        val checks = SQUAT_JOINTS.map { j ->
            SensorCalibration.spanCheck(j, st.pf.getValue(j), cap.pf.getValue(j), cfg.expected[j]?.spanPf ?: 0f, cfg.minSpanFrac)
        }
        state = if (checks.all { it.plausible }) {
            events += SquatEvent(wallMs, "DONE", "Calibration done: knee and hip mapped pF → degrees")
            SquatState.Done(SensorCalibration.calibrate(st, cap, cfg.clamp), st, cap, checks)
        } else {
            val bad = checks.filter { !it.plausible }
            events += SquatEvent(wallMs, "WARNING", "Check the " + bad.joinToString(" and ") { "${it.joint} sensor" } +
                " — squat − stand span only " + bad.joinToString(", ") { "%.0f%%".format(it.fraction * 100) } + " of the expected")
            SquatState.Warning(checks, st, cap, wallMs)
        }
        return state
    }

    /** After a [SquatState.Warning]: keep the stand capture, capture the deep squat again. */
    fun retrySquat(wallMs: Long = lastT) {
        if (state !is SquatState.Warning) return
        squat = null; hold.clear()
        events += SquatEvent(wallMs, "RETRY", "Retry deep squat")
        state = SquatState.Capturing(SquatPose.SQUAT, 0f, false, SQUAT_JOINTS.associateWith { 0f }, retry = true)
    }

    /** Test hook: replace the stand capture (e.g. a bad one) before the squat is captured. */
    internal fun forceStand(c: SensorCapture) {
        stand = c
        state = SquatState.Capturing(SquatPose.SQUAT, 0f, false, SQUAT_JOINTS.associateWith { 0f })
    }

    companion object {
        /** Runs the whole calibration over the clip timeline (no UI); returns the final state. */
        fun runOn(d: SquatData, from: Int = 0, to: Int = d.n): Pair<SquatCalibrator, SquatState> {
            val c = SquatCalibrator(d.meta.calibration); c.start(d.tMs(from))
            for (i in from until to) {
                val st = c.update(d.tMs(i), d.pfAt(i), d.refAt(i))
                if (st !is SquatState.Capturing) break
            }
            return c to c.state
        }
    }
}
