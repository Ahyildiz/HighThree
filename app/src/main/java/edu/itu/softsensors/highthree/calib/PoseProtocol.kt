package edu.itu.softsensors.highthree.calib

import edu.itu.softsensors.highthree.vision.BodyPart
import kotlin.math.sqrt

/** Target range for one channel during one pose (degrees). */
data class Target(val channelId: String, val min: Float, val max: Float) {
    operator fun contains(v: Float) = v in min..max
    val mid get() = (min + max) / 2f
}

data class PoseStep(val id: String, val name: String, val cue: String, val targets: List<Target>)

/** The five guided poses per body part (hand: per-finger channels; limbs: per-joint). */
object Protocols {
    private fun hand(vararg r: Pair<String, ClosedFloatingPointRange<Float>>) = r.map { Target(it.first, it.second.start, it.second.endInclusive) }
    private val ANY = 0f..140f

    fun forPart(part: BodyPart): List<PoseStep> = when {
        part.isHand -> listOf(
            // Open/reopen: a flat hand reads slightly negative (hyperextension) and an index can sit near 29°;
            // an open hand cannot be "too open", and the fist still starts at 55°.
            PoseStep("open", "Open hand", "Spread all five fingers", hand("thumb" to -25f..40f, "index" to -25f..35f, "middle" to -25f..35f, "ring" to -25f..35f, "pinky" to -25f..35f)),
            PoseStep("fist", "Fist", "Close the hand, keep wrist still", hand("thumb" to 15f..90f, "index" to 55f..130f, "middle" to 55f..130f, "ring" to 55f..130f, "pinky" to 55f..130f)),
            PoseStep("half", "Half bend", "Bend fingers to about 50%", hand("thumb" to 0f..60f, "index" to 22f..60f, "middle" to 22f..60f, "ring" to 22f..60f, "pinky" to 22f..60f)),
            PoseStep("pinch", "Pinch", "Touch thumb and index", hand("thumb" to 10f..70f, "index" to 18f..75f, "middle" to ANY, "ring" to ANY, "pinky" to ANY)),
            PoseStep("reopen", "Reopen", "Open the hand again and hold", hand("thumb" to -25f..40f, "index" to -25f..35f, "middle" to -25f..35f, "ring" to -25f..35f, "pinky" to -25f..35f)),
        )
        part.isArm -> listOf(
            PoseStep("straight", "Arm straight", "Arm down by your side, elbow straight", listOf(Target("shoulder", 0f, 35f), Target("elbow", 0f, 25f), Target("wrist", 0f, 35f))),
            PoseStep("elbow90", "Elbow 90°", "Bend the elbow to a right angle", listOf(Target("shoulder", 0f, 50f), Target("elbow", 70f, 110f), Target("wrist", 0f, 45f))),
            PoseStep("elbowfull", "Full elbow flexion", "Bend the elbow as far as you can", listOf(Target("shoulder", 0f, 70f), Target("elbow", 110f, 175f), Target("wrist", 0f, 60f))),
            PoseStep("shoulder90", "Shoulder raise 90°", "Raise the straight arm to the side", listOf(Target("shoulder", 70f, 115f), Target("elbow", 0f, 35f), Target("wrist", 0f, 45f))),
            PoseStep("rest", "Rest", "Lower the arm and relax", listOf(Target("shoulder", 0f, 35f), Target("elbow", 0f, 35f), Target("wrist", 0f, 45f))),
        )
        part.isLeg -> listOf(
            PoseStep("stand", "Stand straight", "Stand tall, weight on both feet", listOf(Target("hip", 0f, 25f), Target("knee", 0f, 20f), Target("ankle", -25f, 35f))),
            PoseStep("knee45", "Knee 45°", "Bend the knee a little", listOf(Target("hip", 0f, 70f), Target("knee", 30f, 62f), Target("ankle", -30f, 45f))),
            PoseStep("knee90", "Knee 90°", "Bend the knee to a right angle", listOf(Target("hip", 0f, 120f), Target("knee", 72f, 112f), Target("ankle", -35f, 55f))),
            PoseStep("heel", "Heel raise", "Rise onto your toes", listOf(Target("hip", 0f, 30f), Target("knee", 0f, 30f), Target("ankle", 35f, 95f))),
            PoseStep("stand2", "Stand", "Back to standing and hold", listOf(Target("hip", 0f, 25f), Target("knee", 0f, 20f), Target("ankle", -25f, 35f))),
        )
        else -> emptyList()
    }
}

enum class EventType { START, CAPTURED, WARNING, RETRY_PASSED, SKIPPED, DONE, SAVED }

data class ProtoEvent(val tMs: Long, val type: EventType, val text: String, val channelId: String? = null)

data class ChannelResult(
    val channelId: String,
    val label: String,
    val passed: Boolean,
    /** stepId -> captured mean value */
    val captured: Map<String, Float>,
    val romMin: Float?,
    val romMax: Float?,
    val retried: Boolean,
)

data class ProtocolResult(
    val part: BodyPart,
    val channels: List<ChannelResult>,
    val events: List<ProtoEvent>,
    val durationMs: Long,
) {
    val passedCount get() = channels.count { it.passed }
    val total get() = channels.size
}

sealed class ProtoState {
    data object Idle : ProtoState()

    /**
     * Capturing pose [stepIndex]. [retryChannel] != null means only that channel is judged (local retry).
     * [holdProgress] 0..1 of the stable hold; [inRange] per judged channel.
     */
    data class Capturing(
        val stepIndex: Int,
        val holdProgress: Float,
        val inRange: Map<String, Boolean>,
        val retryChannel: String? = null,
        val keptChannels: List<String> = emptyList(),
        val inView: Boolean = true,
    ) : ProtoState()

    /** "Check your <joint>": [failedChannel] moved / left the frame; [keptChannels] were saved. */
    data class Warning(
        val stepIndex: Int,
        val title: String,
        val reason: String,
        val keptChannels: List<String>,
        val failedChannel: String,
        val atMs: Long,
    ) : ProtoState()

    data class Done(val result: ProtocolResult) : ProtoState()
}

/**
 * Pure state machine for the guided five-pose capture.
 * Feed [update] with channel values (degrees) at time tMs. A pose is captured automatically when all judged channels
 * are inside their target range and stable (std < [stdThreshold]) for [holdMs]. If exactly one channel leaves the
 * frame or moves during a hold that is at least [warnAfter] complete, a [ProtoState.Warning] names it; the other
 * channels are kept, and [retry] captures only the failed channel.
 */
class PoseProtocol(
    val part: BodyPart,
    val steps: List<PoseStep> = Protocols.forPart(part),
    val holdMs: Long = 1500,
    val stdThreshold: Float = 5f,
    val warnAfter: Float = 0.35f,
    /** A missing channel must stay missing this long before it counts as "left the frame". */
    val missingGraceMs: Long = 300,
) {
    private val channelLabels = part.channels.associate { it.id to it.label }
    val channelIds: List<String> = part.channels.map { it.id }

    var state: ProtoState = ProtoState.Idle; private set
    private val events = ArrayList<ProtoEvent>()
    private var t0 = -1L
    private var lastT = 0L

    /** stepIndex -> channel -> captured value */
    private val captured = HashMap<Int, MutableMap<String, Float>>()
    private val failed = HashMap<Int, MutableSet<String>>()
    private val retried = HashSet<String>()
    private val romMin = HashMap<String, Float>()
    private val romMax = HashMap<String, Float>()

    private var holdStart = -1L
    private val window = ArrayDeque<Pair<Long, Map<String, Float>>>()
    private var missingSince = HashMap<String, Long>()

    val eventLog: List<ProtoEvent> get() = events.toList()
    fun label(ch: String) = channelLabels[ch] ?: ch
    fun step(i: Int) = steps[i]
    fun rel(tMs: Long) = if (t0 < 0) 0 else tMs - t0

    fun start(tMs: Long) {
        require(steps.isNotEmpty()) { "no protocol for $part" }
        t0 = tMs; lastT = tMs
        events.clear(); captured.clear(); failed.clear(); retried.clear(); romMin.clear(); romMax.clear()
        events += ProtoEvent(0, EventType.START, "Calibration started (${part.label})")
        enterStep(0, null)
    }

    private fun enterStep(i: Int, retry: String?) {
        resetHold()
        state = ProtoState.Capturing(i, 0f, emptyMap(), retry, captured[i]?.keys?.toList() ?: emptyList())
    }

    private fun resetHold() { holdStart = -1; window.clear(); missingSince.clear() }

    private fun judged(s: ProtoState.Capturing): List<Target> {
        val ts = steps[s.stepIndex].targets
        return if (s.retryChannel != null) ts.filter { it.channelId == s.retryChannel } else ts
    }

    fun update(tMs: Long, values: Map<String, Float>, inView: Boolean = true): ProtoState {
        lastT = tMs
        for ((k, v) in values) {
            romMin[k] = minOf(romMin[k] ?: v, v); romMax[k] = maxOf(romMax[k] ?: v, v)
        }
        val s = state as? ProtoState.Capturing ?: return state
        val targets = judged(s)
        val present = targets.associate { it.channelId to values[it.channelId] }
        // track missing channels with a grace period
        for ((ch, v) in present) if (v == null || !inView) missingSince.putIfAbsent(ch, tMs) else missingSince.remove(ch)
        val inRange = targets.associate { t -> t.channelId to (present[t.channelId]?.let { it in t } == true) }

        if (holdStart < 0) {
            if (inRange.values.all { it } && inView) {
                holdStart = tMs; window.clear(); window.addLast(tMs to present.mapValues { it.value!! })
            }
            state = s.copy(holdProgress = 0f, inRange = inRange, inView = inView)
            return state
        }

        val progress = ((tMs - holdStart).toFloat() / holdMs).coerceIn(0f, 1f)
        val missing = missingSince.filter { tMs - it.value >= missingGraceMs }.keys
        val presentVals = present.filterValues { it != null }.mapValues { it.value!! }
        if (presentVals.isNotEmpty()) window.addLast(tMs to presentVals)
        while (window.isNotEmpty() && tMs - window.first().first > holdMs) window.removeFirst()
        val std = targets.associate { it.channelId to stdOf(it.channelId) }
        val bad = targets.filter { t ->
            val ch = t.channelId
            ch in missing || (present[ch] != null && (present[ch]!! !in t || (std[ch] ?: 0f) > stdThreshold * 2))
        }.map { it.channelId }
        // brief gaps inside the grace period are tolerated
        val transientGap = targets.any { present[it.channelId] == null && it.channelId !in missing }

        if (bad.isNotEmpty()) {
            return if (progress >= warnAfter && bad.size == 1 && targets.size > 1) {
                warn(s, bad.first(), if (bad.first() in missing) "left the frame" else "moved during the hold", tMs)
            } else if (progress >= warnAfter && bad.size == 1 && s.retryChannel != null && bad.first() in missing) {
                warn(s, bad.first(), "left the frame", tMs)
            } else {
                resetHold()
                state = s.copy(holdProgress = 0f, inRange = inRange, inView = inView)
                state
            }
        }
        if (transientGap) { state = s.copy(holdProgress = progress, inRange = inRange, inView = inView); return state }

        if (progress >= 1f && targets.all { (std[it.channelId] ?: 0f) <= stdThreshold }) {
            val means = targets.associate { it.channelId to meanOf(it.channelId) }
            val stepMap = captured.getOrPut(s.stepIndex) { HashMap() }
            stepMap.putAll(means)
            failed[s.stepIndex]?.removeAll(means.keys)
            if (s.retryChannel != null) {
                retried += s.retryChannel
                events += ProtoEvent(rel(tMs), EventType.RETRY_PASSED, "${label(s.retryChannel).cap()} retry passed", s.retryChannel)
            } else {
                events += ProtoEvent(rel(tMs), EventType.CAPTURED, "Pose ${s.stepIndex + 1} captured: ${steps[s.stepIndex].name}")
            }
            advance(s.stepIndex, tMs)
            return state
        }
        if (progress >= 1f) {
            // held long enough but still settling: keep the window sliding
            state = s.copy(holdProgress = 0.99f, inRange = inRange, inView = inView)
            return state
        }
        state = s.copy(holdProgress = progress, inRange = inRange, inView = inView)
        return state
    }

    private fun warn(s: ProtoState.Capturing, ch: String, reason: String, tMs: Long): ProtoState {
        val targets = judged(s)
        // keep the channels that were stable and in range during this hold
        val kept = (if (s.retryChannel == null) targets.map { it.channelId }.filter { it != ch } else emptyList())
        val stepMap = captured.getOrPut(s.stepIndex) { HashMap() }
        for (k in kept) stepMap[k] = meanOf(k)
        failed.getOrPut(s.stepIndex) { HashSet() } += ch
        val allKept = stepMap.keys.filter { it != ch }
        val title = "Check your ${label(ch)}"
        events += ProtoEvent(rel(tMs), EventType.WARNING, "$title — $reason (pose ${s.stepIndex + 1})", ch)
        resetHold()
        state = ProtoState.Warning(s.stepIndex, title, reason, allKept, ch, rel(tMs))
        return state
    }

    /** Local retry: capture only the failed channel, keep the others. */
    fun retry() {
        val w = state as? ProtoState.Warning ?: return
        enterStep(w.stepIndex, w.failedChannel)
    }

    /** Give up on the failed channel for this pose (it is reported as failed) and continue. */
    fun skipFailed() {
        val w = state as? ProtoState.Warning ?: return
        events += ProtoEvent(rel(lastT), EventType.SKIPPED, "${label(w.failedChannel).cap()} skipped (pose ${w.stepIndex + 1})", w.failedChannel)
        advance(w.stepIndex, lastT)
    }

    private fun advance(i: Int, tMs: Long) {
        if (i + 1 < steps.size) enterStep(i + 1, null)
        else {
            events += ProtoEvent(rel(tMs), EventType.DONE, "All poses done")
            state = ProtoState.Done(result(tMs))
        }
    }

    fun result(tMs: Long = lastT): ProtocolResult {
        val chs = part.channels.map { ch ->
            val caps = steps.indices.mapNotNull { i -> captured[i]?.get(ch.id)?.let { steps[i].id to it } }.toMap()
            val anyFailed = failed.values.any { ch.id in it }
            ChannelResult(
                channelId = ch.id, label = ch.label,
                passed = !anyFailed && caps.size == steps.size,
                captured = caps,
                romMin = romMin[ch.id], romMax = romMax[ch.id],
                retried = ch.id in retried,
            )
        }
        return ProtocolResult(part, chs, events.toList(), (tMs - t0).coerceAtLeast(0))
    }

    private fun values(ch: String) = window.mapNotNull { it.second[ch] }
    private fun meanOf(ch: String) = values(ch).let { if (it.isEmpty()) Float.NaN else it.average().toFloat() }
    private fun stdOf(ch: String): Float {
        val v = values(ch)
        if (v.size < 2) return 0f
        val m = v.average()
        return sqrt(v.sumOf { (it - m) * (it - m) } / v.size).toFloat()
    }

    private fun String.cap() = replaceFirstChar { it.uppercase() }
}
