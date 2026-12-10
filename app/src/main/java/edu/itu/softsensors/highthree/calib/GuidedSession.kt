package edu.itu.softsensors.highthree.calib

import edu.itu.softsensors.highthree.data.AngleSeries
import edu.itu.softsensors.highthree.vision.AngleSnapshot
import edu.itu.softsensors.highthree.vision.BodyPart
import edu.itu.softsensors.highthree.vision.HandCalibration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Collects a time series of angle values (downsampled to at most [maxRows] when exported). */
class SeriesRecorder(private val maxRows: Int = 3000) {
    private val t = ArrayList<Long>()
    private val cols = LinkedHashMap<String, ArrayList<Float?>>()
    private var t0 = -1L

    @Synchronized fun add(tMs: Long, values: Map<String, Float>) {
        if (t0 < 0) t0 = tMs
        val i = t.size
        t += tMs - t0
        for (k in values.keys) if (k !in cols) cols[k] = ArrayList<Float?>().apply { repeat(i) { add(null) } }
        for ((k, col) in cols) col += values[k]
    }

    /** Align time zero with an external clock (e.g. the protocol start) so event marks line up. */
    @Synchronized fun begin(t0Ms: Long) { clear(); t0 = t0Ms }

    @Synchronized fun size() = t.size
    @Synchronized fun clear() { t.clear(); cols.clear(); t0 = -1 }
    val startMs get() = t0

    /** Last [windowMs] of data (for live charts). */
    @Synchronized fun tail(windowMs: Long): AngleSeries {
        if (t.isEmpty()) return AngleSeries()
        val from = t.indexOfFirst { it >= t.last() - windowMs }.coerceAtLeast(0)
        return AngleSeries(t.subList(from, t.size).toList(), cols.mapValues { it.value.subList(from, t.size).toList() })
    }

    @Synchronized fun export(): AngleSeries {
        if (t.size <= maxRows) return AngleSeries(t.toList(), cols.mapValues { it.value.toList() })
        val step = t.size.toDouble() / maxRows
        val idx = (0 until maxRows).map { (it * step).toInt() }
        return AngleSeries(idx.map { t[it] }, cols.mapValues { c -> idx.map { c.value[it] } })
    }
}

/**
 * One guided calibration run shared by the guided screens: wraps [PoseProtocol], feeds it with the hub's
 * channel values, and records the channel series for the warning detail / saved session.
 */
class GuidedSession(val part: BodyPart, private val clock: () -> Long) {
    val protocol = PoseProtocol(part)
    val recorder = SeriesRecorder()
    val startedAt = System.currentTimeMillis()
    private var startMono = -1L
    private val _state = MutableStateFlow<ProtoState>(ProtoState.Idle)
    val state: StateFlow<ProtoState> = _state.asStateFlow()
    var patientId: String? = null
    var savedSessionId: String? = null

    fun start() {
        startMono = clock()
        recorder.begin(startMono)
        protocol.start(startMono)
        _state.value = protocol.state
    }

    /** Called for every processed snapshot (any thread). */
    @Synchronized fun onSnapshot(s: AngleSnapshot) {
        if (startMono < 0 || s.part != part) {
            if (startMono >= 0 && protocol.state is ProtoState.Capturing) _state.value = protocol.update(clock(), emptyMap(), inView = false)
            return
        }
        val now = clock()
        recorder.add(now, s.channels)
        val before = protocol.state
        if (part.isHand && before is ProtoState.Capturing) {
            if (holdStep != before.stepIndex) { holdRaw.clear(); holdStep = before.stepIndex }
            if (s.inView && s.rawValues.isNotEmpty()) holdRaw.addLast(now to s.rawValues)
            while (holdRaw.isNotEmpty() && now - holdRaw.first().first > protocol.holdMs) holdRaw.removeFirst()
        }
        if (before is ProtoState.Capturing) _state.value = protocol.update(now, s.channels, s.inView)
        // the "open" / "fist" pose was just captured -> the per-joint MEDIAN of the uncalibrated joint values over its
        // hold window (one glitched frame must not become the calibration point) is this hand's point
        if (part.isHand && before is ProtoState.Capturing && passed(before.stepIndex, protocol.state)) {
            val v = HandCalibration.captureMedian(holdRaw.map { it.second })
            holdRaw.clear(); holdStep = -1
            when (protocol.step(before.stepIndex).id) {
                "open" -> if (zero == null && v.isNotEmpty()) { zero = v; onZero?.invoke(v) }
                "fist" -> if (fist == null && v.isNotEmpty()) { fist = v; onFist?.invoke(v) }
            }
        }
    }

    /** Raw joint values of the current step's last [PoseProtocol.holdMs] (hands only). */
    private val holdRaw = ArrayDeque<Pair<Long, Map<String, Float>>>()
    private var holdStep = -1

    private fun passed(step: Int, st: ProtoState) = when (st) {
        is ProtoState.Capturing -> st.stepIndex > step
        is ProtoState.Done -> true
        else -> false
    }

    /** Open-hand raw values captured at the "open" pose (hands only); saved with the session. */
    @Volatile var zero: Map<String, Float>? = null; private set
    /** Fist raw values captured at the "fist" pose (hands only); saved with the session. */
    @Volatile var fist: Map<String, Float>? = null; private set
    /** Called once when [zero] / [fist] is captured (the app stores them in settings). */
    var onZero: ((Map<String, Float>) -> Unit)? = null
    var onFist: ((Map<String, Float>) -> Unit)? = null

    @Synchronized fun retry() { protocol.retry(); _state.value = protocol.state }
    @Synchronized fun skip() { protocol.skipFailed(); _state.value = protocol.state }
    fun relNow() = (clock() - startMono).coerceAtLeast(0)
}
