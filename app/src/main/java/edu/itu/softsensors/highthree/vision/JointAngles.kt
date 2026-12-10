package edu.itu.softsensors.highthree.vision

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.sqrt

/** Pure-Kotlin joint-angle maths (no Android imports, unit-tested on the JVM). */
object JointAngles {

    /** Angle at [b] between the rays b->a and b->c, in degrees (0..180). NaN if a ray has zero length. */
    fun angleDeg(a: Lm, b: Lm, c: Lm): Float {
        val ux = a.x - b.x; val uy = a.y - b.y; val uz = a.z - b.z
        val vx = c.x - b.x; val vy = c.y - b.y; val vz = c.z - b.z
        val nu = sqrt(ux * ux + uy * uy + uz * uz)
        val nv = sqrt(vx * vx + vy * vy + vz * vz)
        if (nu < 1e-9f || nv < 1e-9f) return Float.NaN
        val cos = ((ux * vx + uy * vy + uz * vz) / (nu * nv)).coerceIn(-1f, 1f)
        return (acos(cos.toDouble()) * 180.0 / PI).toFloat()
    }

    /** Flexion: 0 when the segment is straight (angle 180), 90 at a right angle. */
    fun flexion(angleDeg: Float): Float = 180f - angleDeg

    fun apply(mode: AngleMode, angle: Float): Float = when (mode) {
        AngleMode.ANGLE -> angle
        AngleMode.FLEXION -> flexion(angle)
        AngleMode.OFFSET_90 -> angle - 90f
        AngleMode.PALM_FLEXION -> angle // already a flexion value (see palmFlexionDeg)
    }

    private fun sub(a: Lm, b: Lm) = floatArrayOf(a.x - b.x, a.y - b.y, a.z - b.z)
    private fun dot(a: FloatArray, b: FloatArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
    private fun cross(a: FloatArray, b: FloatArray) =
        floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
    private fun unit(a: FloatArray): FloatArray? {
        val n = sqrt(dot(a, a)); return if (n < 1e-9f) null else floatArrayOf(a[0] / n, a[1] / n, a[2] / n)
    }

    /**
     * Palm frame from hand landmarks wrist(0), index MCP(5), middle MCP(9), pinky MCP(17): returns the palm normal
     * pointing out of the palm (flexion side) and the palm long axis wrist->middle MCP made orthogonal to it.
     * In MediaPipe's camera axes (x right, y down, z away) (5-0) x (17-0) points out of the palm of a right hand;
     * for left-handed geometry it is negated. Null when the palm is degenerate.
     */
    fun palmFrame(p: List<Lm>, rightHanded: Boolean): Pair<FloatArray, FloatArray>? {
        if (p.size < 21) return null
        val n0 = unit(cross(sub(p[5], p[0]), sub(p[17], p[0]))) ?: return null
        val n = if (rightHanded) n0 else floatArrayOf(-n0[0], -n0[1], -n0[2])
        val l0 = sub(p[9], p[0])
        val d = dot(l0, n)
        val l = unit(floatArrayOf(l0[0] - d * n[0], l0[1] - d * n[1], l0[2] - d * n[2])) ?: return null
        return n to l
    }

    /**
     * Sign self-check: mean over the four fingers of how far the distal bend (PIP->DIP vs MCP->PIP) points along the
     * palm normal. Fingers curl toward the palm, so this is > 0 when the palm normal sign is right (≈ 0 for a flat hand).
     */
    fun curlAlongNormal(p: List<Lm>, rightHanded: Boolean): Float {
        val (n, _) = palmFrame(p, rightHanded) ?: return Float.NaN
        val vals = listOf(5, 9, 13, 17).mapNotNull { b ->
            val u1 = unit(sub(p[b + 1], p[b])) ?: return@mapNotNull null
            val u2 = unit(sub(p[b + 3], p[b + 1])) ?: return@mapNotNull null
            dot(floatArrayOf(u2[0] - u1[0], u2[1] - u1[1], u2[2] - u1[2]), n)
        }
        return if (vals.isEmpty()) Float.NaN else vals.average().toFloat()
    }

    /**
     * MCP flexion of the phalanx [mcp]->[pip] in degrees: atan2(component toward the palm, component along the palm
     * long axis). Splay (sideways component) is ignored, so straight fingers read 0 at any spread; a finger bent to
     * point straight out of the palm reads 90. NaN if degenerate.
     */
    fun palmFlexionDeg(p: List<Lm>, mcp: Int, pip: Int, rightHanded: Boolean): Float {
        val (n, l) = palmFrame(p, rightHanded) ?: return Float.NaN
        if (mcp >= p.size || pip >= p.size) return Float.NaN
        val v = unit(sub(p[pip], p[mcp])) ?: return Float.NaN
        return (atan2(dot(v, n).toDouble(), dot(v, l).toDouble()) * 180.0 / PI).toFloat()
    }

    /**
     * Raw (unfiltered) joint values for [part] from [frame]; joints whose landmarks are missing are omitted.
     * Pose joints use 3D world landmarks when present (falls back to normalized), hand joints use hand world landmarks.
     */
    fun compute(part: BodyPart, frame: TrackingFrame): Map<String, Float> {
        val out = LinkedHashMap<String, Float>()
        val poseSrc = frame.poseWorld ?: frame.pose
        val hand = part.side?.let { if (part.isHand) frame.hand(it) else null }
        val handSrc = hand?.let { it.world.ifEmpty { it.landmarks } }
        for (j in part.joints) {
            val pts = if (j.source == Source.POSE) poseSrc else handSrc
            if (pts == null || j.a >= pts.size || j.b >= pts.size || j.c >= pts.size) continue
            if (j.source == Source.POSE) {
                val vis = frame.pose
                if (vis != null && listOf(j.a, j.b, j.c).any { it < vis.size && vis[it].visibility < PartVisibility.MIN_VISIBILITY }) continue
            }
            if (j.mode == AngleMode.PALM_FLEXION) {
                val h = hand ?: continue
                val v = palmFlexionDeg(pts, j.a, j.b, h.rightHandedGeometry)
                if (!v.isNaN()) out[j.id] = v
                continue
            }
            val ang = angleDeg(pts[j.a], pts[j.b], pts[j.c])
            if (!ang.isNaN()) out[j.id] = apply(j.mode, ang)
        }
        return out
    }

    /** Average the joints of each channel (hand: per finger). Channels with no joints present are omitted. */
    fun channels(part: BodyPart, joints: Map<String, Float>): Map<String, Float> {
        val out = LinkedHashMap<String, Float>()
        for (ch in part.channels) {
            val v = ch.jointIds.mapNotNull { joints[it] }
            if (v.size == ch.jointIds.size) out[ch.id] = v.average().toFloat()
        }
        return out
    }
}

/**
 * One-Euro filter (Casiez et al., CHI 2012): low lag when moving fast, strong smoothing when still.
 * [minCutoff] Hz sets the jitter reduction at rest, [beta] the speed coefficient.
 */
class OneEuroFilter(
    var minCutoff: Double = 1.0,
    var beta: Double = 0.02,
    var dCutoff: Double = 1.0,
) {
    private var xPrev = Double.NaN
    private var dxPrev = 0.0
    private var tPrev = Double.NaN

    private fun alpha(cutoff: Double, dt: Double): Double {
        val tau = 1.0 / (2 * PI * cutoff)
        return 1.0 / (1.0 + tau / dt)
    }

    /** Filter [value] observed at time [tSec] (seconds, monotonic). */
    fun filter(value: Double, tSec: Double): Double {
        if (xPrev.isNaN() || tPrev.isNaN()) {
            xPrev = value; tPrev = tSec; dxPrev = 0.0
            return value
        }
        val dt = (tSec - tPrev).let { if (it <= 1e-6) 1e-3 else it }
        val dx = (value - xPrev) / dt
        val aD = alpha(dCutoff, dt)
        val dxHat = aD * dx + (1 - aD) * dxPrev
        val cutoff = minCutoff + beta * abs(dxHat)
        val a = alpha(cutoff, dt)
        val xHat = a * value + (1 - a) * xPrev
        xPrev = xHat; dxPrev = dxHat; tPrev = tSec
        return xHat
    }

    fun reset() { xPrev = Double.NaN; tPrev = Double.NaN; dxPrev = 0.0 }
}

/** Running min/max of one angle (range of motion). */
class RomTracker {
    var min: Float = Float.NaN; private set
    var max: Float = Float.NaN; private set
    val hasData get() = !min.isNaN()
    val range: Float get() = if (hasData) max - min else 0f

    fun update(v: Float) {
        if (v.isNaN()) return
        if (min.isNaN() || v < min) min = v
        if (max.isNaN() || v > max) max = v
    }

    fun reset() { min = Float.NaN; max = Float.NaN }
}

enum class Smoothing(val minCutoff: Double, val beta: Double) {
    LOW(3.0, 0.05), MEDIUM(1.0, 0.02), HIGH(0.3, 0.007)
}

data class Rom(val min: Float, val max: Float)

/** Raw (model) joint value with the hand open/straight and in a full fist. */
data class JointCal(val open: Float, val fist: Float)

/**
 * Per-joint two-point linear hand calibration: MediaPipe's hand world landmarks carry a large per-joint
 * offset on a flat hand (e.g. index DIP ~41°, middle PIP ~30°) and compress the range, so each joint is mapped
 *   value = (raw - open) / (fist - open) * anatomical fist angle, clamped to [CLAMP_MIN, anatomical + OVERSHOOT].
 * User points are validated per joint ([validate]) and captured as the median over a pose's hold window.
 * Raw = the model angle (MCP: [AngleMode.PALM_FLEXION], others 3-point flexion), smoothed, never a running minimum.
 *
 * [DEFAULTS] are SINGLE-SUBJECT defaults measured from one recording (docs/data/live_joints_flat_fist.csv: left hand,
 * front camera, flat 1-21 s + 30.5-34 s, fist 35-40 s; derived with tools/hand_calib_from_csv.py) and used for both
 * hands. A user's own values replace them per hand side: "open" from Guided pose 1 or the Track Zero button, "fist"
 * from the Guided fist pose (settings handZero / handFist, reset in Settings).
 */
object HandCalibration {
    const val CLAMP_MIN = -10f
    const val CLAMP_MAX = 120f
    /** A narrower open->fist span than this is treated as this span (keeps noise from being blown up). */
    const val MIN_SPAN = 10f

    /** Target angle for a full fist: MCP 85, PIP 100, DIP 70, thumb MCP 50, thumb IP 75. */
    fun anatomicalFist(jointId: String): Float = when {
        jointId == "thumb_mcp" -> 50f
        jointId == "thumb_ip" -> 75f
        jointId.endsWith("_mcp") -> 85f
        jointId.endsWith("_pip") -> 100f
        jointId.endsWith("_dip") -> 70f
        else -> 90f
    }

    val DEFAULTS: Map<String, JointCal> = mapOf(
        "thumb_mcp" to JointCal(11.9f, 30.2f),
        "thumb_ip" to JointCal(21.4f, 52.0f),
        "index_mcp" to JointCal(6.5f, 46.3f),
        "index_pip" to JointCal(8.4f, 88.8f),
        "index_dip" to JointCal(41.3f, 55.9f),
        "middle_mcp" to JointCal(6.6f, 43.9f),
        "middle_pip" to JointCal(29.7f, 93.4f),
        "middle_dip" to JointCal(5.1f, 86.9f),
        "ring_mcp" to JointCal(10.1f, 54.5f),
        "ring_pip" to JointCal(20.8f, 91.4f),
        "ring_dip" to JointCal(4.9f, 69.8f),
        "pinky_mcp" to JointCal(-2.2f, 41.3f),
        "pinky_pip" to JointCal(18.2f, 76.7f),
        "pinky_dip" to JointCal(19.9f, 76.3f),
    )

    /** Settings key for a hand part ("HAND_L"/"HAND_R"), null for limbs. */
    fun key(part: BodyPart): String? = if (part.isHand) part.name else null

    /** Fingers (of 5) whose joints all have a user value in [points] (Settings summary). */
    fun fingersCovered(points: Map<String, Float>?): Int =
        if (points.isNullOrEmpty()) 0 else BodyPart.HAND_L.channels.count { ch -> ch.jointIds.all { it in points } }

    /** Readings may go this far past the anatomical fist angle (no linear run-away to a flat 120). */
    const val OVERSHOOT = 15f
    /** A user open value further than this from the default open is ignored for that joint. */
    const val MAX_OPEN_SHIFT = 35f
    /** A user fist must lie at least this fraction of the default span above the open point ... */
    const val MIN_SPAN_FRACTION = 0.5f
    /** ... and at least this many degrees (capped at the default span itself for joints whose default span is smaller). */
    const val MIN_SPAN_DEG = 20f

    /** Upper clamp per joint: anatomical fist + [OVERSHOOT] (MCP 100, PIP 115, DIP 85, thumb MCP 65, thumb IP 90). */
    fun clampMax(jointId: String): Float = if (jointId in DEFAULTS) anatomicalFist(jointId) + OVERSHOOT else CLAMP_MAX

    private fun defaultSpan(d: JointCal) = d.fist - d.open

    /** Smallest accepted user open->fist span for [jointId]. */
    fun minUserSpan(jointId: String): Float {
        val span = DEFAULTS[jointId]?.let(::defaultSpan) ?: return MIN_SPAN_DEG
        return maxOf(MIN_SPAN_FRACTION * span, minOf(MIN_SPAN_DEG, span))
    }

    /** Result of checking a user's captured points: only the accepted values, plus the rejected joint ids. */
    data class Validation(
        val open: Map<String, Float>,
        val fist: Map<String, Float>,
        val rejectedOpen: List<String>,
        val rejectedFist: List<String>,
    ) {
        val total get() = DEFAULTS.size
        val anyRejected get() = rejectedOpen.isNotEmpty() || rejectedFist.isNotEmpty()
        fun describe(): String = "open ${open.size}/$total used" +
            (if (rejectedOpen.isEmpty()) "" else " (rejected ${rejectedOpen.joinToString(",")})") +
            ", fist ${fist.size}/$total used" +
            (if (rejectedFist.isEmpty()) "" else " (rejected ${rejectedFist.joinToString(",")})")
    }

    /**
     * Per-joint check of a user's (open, fist) points:
     *  - open is ignored if it is more than [MAX_OPEN_SHIFT] from the default open;
     *  - fist is accepted only if fist - open >= [minUserSpan] (0.5 x default span, and >= 20° unless the default span
     *    is smaller), where open = the accepted user open or else the default open.
     * Unknown / non-finite values are dropped. A rejected fist falls back to open + default span in [effective].
     */
    fun validate(userOpen: Map<String, Float>?, userFist: Map<String, Float>?): Validation {
        val open = LinkedHashMap<String, Float>(); val fist = LinkedHashMap<String, Float>()
        val badOpen = ArrayList<String>(); val badFist = ArrayList<String>()
        for ((id, d) in DEFAULTS) {
            val o = userOpen?.get(id)
            if (o != null) { if (o.isFinite() && kotlin.math.abs(o - d.open) <= MAX_OPEN_SHIFT) open[id] = o else badOpen += id }
            val f = userFist?.get(id) ?: continue
            if (f.isFinite() && f - (open[id] ?: d.open) >= minUserSpan(id)) fist[id] = f else badFist += id
        }
        return Validation(open, fist, badOpen, badFist)
    }

    /**
     * Defaults with the user's validated open / fist values laid over them. A joint without an accepted user fist keeps
     * the default span from its (user or default) open point.
     */
    fun effective(userOpen: Map<String, Float>?, userFist: Map<String, Float>?): Map<String, JointCal> {
        val v = validate(userOpen, userFist)
        return DEFAULTS.mapValues { (id, d) ->
            val o = v.open[id] ?: d.open
            JointCal(o, v.fist[id] ?: if (id in v.open) o + defaultSpan(d) else d.fist)
        }
    }

    /** Settings sanitised on load: drops rejected user points per hand (empty hands removed). */
    fun sanitize(zero: Map<String, Map<String, Float>>, fist: Map<String, Map<String, Float>>):
        Triple<Map<String, Map<String, Float>>, Map<String, Map<String, Float>>, Map<String, Validation>> {
        val z = LinkedHashMap<String, Map<String, Float>>(); val f = LinkedHashMap<String, Map<String, Float>>()
        val report = LinkedHashMap<String, Validation>()
        for (key in (zero.keys + fist.keys)) {
            val v = validate(zero[key], fist[key])
            if (v.open.isNotEmpty()) z[key] = v.open
            if (v.fist.isNotEmpty()) f[key] = v.fist
            report[key] = v
        }
        return Triple(z, f, report)
    }

    fun value(raw: Float, cal: JointCal, anatomical: Float, max: Float = anatomical + OVERSHOOT): Float =
        ((raw - cal.open) / maxOf(cal.fist - cal.open, MIN_SPAN) * anatomical).coerceIn(CLAMP_MIN, max)

    fun apply(raw: Map<String, Float>, cal: Map<String, JointCal> = DEFAULTS): Map<String, Float> =
        raw.mapValues { (id, v) -> cal[id]?.let { value(v, it, anatomicalFist(id), clampMax(id)) } ?: v.coerceIn(CLAMP_MIN, CLAMP_MAX) }

    /** A captured reading (open or fist); only finite values are kept. */
    fun capture(raw: Map<String, Float>): Map<String, Float> = raw.filterValues { it.isFinite() }

    /** Per-joint median of several readings (the frames of a pose's hold window); non-finite values are skipped. */
    fun captureMedian(frames: List<Map<String, Float>>): Map<String, Float> {
        val ids = LinkedHashSet<String>(); frames.forEach { ids += it.keys }
        val out = LinkedHashMap<String, Float>()
        for (id in ids) {
            val v = frames.mapNotNull { it[id]?.takeIf(Float::isFinite) }.sorted()
            if (v.isEmpty()) continue
            out[id] = if (v.size % 2 == 1) v[v.size / 2] else (v[v.size / 2 - 1] + v[v.size / 2]) / 2f
        }
        return out
    }
}

/** Smoothed angles + ROM for the currently measured part. */
data class AngleSnapshot(
    val part: BodyPart? = null,
    val values: Map<String, Float> = emptyMap(),
    val rom: Map<String, Rom> = emptyMap(),
    val timestampMs: Long = 0L,
    /** Channel values (hand: one per finger = mean of its 3 joints; limbs: same as the joint). */
    val channels: Map<String, Float> = emptyMap(),
    /** True when the part is currently "in view" (all landmarks visible). */
    val inView: Boolean = false,
    /** Smoothed joint values before the hand calibration (what open / fist readings are captured from). */
    val rawValues: Map<String, Float> = emptyMap(),
)

/** Stateful per-joint One-Euro filters and ROM trackers. Resets itself when the measured part changes. */
class AngleProcessor(smoothing: Smoothing = Smoothing.MEDIUM) {
    var smoothing: Smoothing = smoothing
        set(v) { field = v; filters.values.forEach { it.minCutoff = v.minCutoff; it.beta = v.beta } }
    private var part: BodyPart? = null
    private val filters = HashMap<String, OneEuroFilter>()
    private val roms = LinkedHashMap<String, RomTracker>()

    /** Holds MediaPipe's 0.5-0.7 s thumb depth flips (hands only; fingers pass through without lag). */
    private val thumbGate = ThumbDepthGate()

    fun reset() { filters.clear(); roms.clear(); thumbGate.reset() }

    /** [calib] = hand calibration for this part (see [HandCalibration]); hands always use it (defaults if null). */
    fun process(part: BodyPart?, frame: TrackingFrame, calib: Map<String, JointCal>? = null): AngleSnapshot {
        if (part != this.part) { reset(); this.part = part }
        if (part == null) return AngleSnapshot(timestampMs = frame.timestampMs)
        val computed = JointAngles.compute(part, frame)
        val raw = if (part.isHand && computed.isNotEmpty()) thumbGate.filter(computed, frame.timestampMs) else computed
        val t = frame.timestampMs / 1000.0
        val smoothed = LinkedHashMap<String, Float>()
        for ((id, v) in raw) {
            val f = filters.getOrPut(id) { OneEuroFilter(smoothing.minCutoff, smoothing.beta) }
            smoothed[id] = f.filter(v.toDouble(), t).toFloat()
        }
        val values = if (part.isHand) LinkedHashMap(HandCalibration.apply(smoothed, calib ?: HandCalibration.DEFAULTS)) else smoothed
        for ((id, v) in values) roms.getOrPut(id) { RomTracker() }.update(v)
        val channels = JointAngles.channels(part, values)
        if (part.isHand) for ((id, v) in channels) roms.getOrPut(id) { RomTracker() }.update(v)
        return AngleSnapshot(
            part = part,
            values = values,
            rom = roms.filterValues { it.hasData }.mapValues { Rom(it.value.min, it.value.max) },
            timestampMs = frame.timestampMs,
            channels = channels,
            inView = PartVisibility.partInView(part, frame),
            rawValues = smoothed,
        )
    }

    fun resetRom() = roms.values.forEach { it.reset() }
}
