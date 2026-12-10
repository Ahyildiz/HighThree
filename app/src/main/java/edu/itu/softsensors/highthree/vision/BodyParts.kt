package edu.itu.softsensors.highthree.vision

/** Where a joint's three points come from. */
enum class Source { POSE, HAND }

/** How the raw 3-point angle is turned into the reported value. */
enum class AngleMode {
    /** Report the angle itself (e.g. shoulder elevation: 0 = arm down, 90 = raised to the side). */
    ANGLE,
    /** 180 - angle: 0 = straight, grows with bending. */
    FLEXION,
    /** angle - 90: neutral ankle ~0, heel raise (plantarflexion) positive. */
    OFFSET_90,
    /**
     * Finger MCP flexion against the palm (hand only): the proximal phalanx [JointDef.a]->[JointDef.b] (MCP->PIP)
     * measured in the palm's flexion plane (palm normal x palm long axis wrist->middle MCP), so a straight finger in
     * the palm plane reads 0 however far it is splayed, and bending toward the palm is positive. [JointDef.c] unused.
     */
    PALM_FLEXION,
}

/**
 * A measured joint: the angle at [b] between [a] and [c].
 * [id] is unique inside a body part (e.g. "elbow", "index_pip").
 */
data class JointDef(
    val id: String,
    val label: String,
    val a: Int,
    val b: Int,
    val c: Int,
    val source: Source,
    val mode: AngleMode,
    /** For FULL_BODY the joint belongs to one side; null for single-sided parts. */
    val side: Side? = null,
)

/** A calibration channel = one or more joints averaged (hand: one channel per finger, like the glove's 5 flex sensors). */
data class Channel(val id: String, val label: String, val jointIds: List<String>)

object PoseIdx {
    const val L_SHOULDER = 11; const val R_SHOULDER = 12
    const val L_ELBOW = 13; const val R_ELBOW = 14
    const val L_WRIST = 15; const val R_WRIST = 16
    const val L_INDEX = 19; const val R_INDEX = 20
    const val L_HIP = 23; const val R_HIP = 24
    const val L_KNEE = 25; const val R_KNEE = 26
    const val L_ANKLE = 27; const val R_ANKLE = 28
    const val L_FOOT = 31; const val R_FOOT = 32

    /** Skeleton edges drawn by the overlay (subset of MediaPipe's POSE_CONNECTIONS, no face). */
    val EDGES = listOf(
        11 to 12, 11 to 13, 13 to 15, 15 to 19, 12 to 14, 14 to 16, 16 to 20,
        11 to 23, 12 to 24, 23 to 24, 23 to 25, 25 to 27, 27 to 31, 27 to 29, 29 to 31,
        24 to 26, 26 to 28, 28 to 32, 28 to 30, 30 to 32,
    )
}

object HandIdx {
    const val WRIST = 0
    val EDGES = listOf(
        0 to 1, 1 to 2, 2 to 3, 3 to 4,
        0 to 5, 5 to 6, 6 to 7, 7 to 8,
        5 to 9, 9 to 10, 10 to 11, 11 to 12,
        9 to 13, 13 to 14, 14 to 15, 15 to 16,
        13 to 17, 0 to 17, 17 to 18, 18 to 19, 19 to 20,
    )
    val FINGERS = listOf("thumb", "index", "middle", "ring", "pinky")
}

private fun armJoints(side: Side, sided: Boolean = false): List<JointDef> {
    val l = side == Side.LEFT
    val sh = if (l) PoseIdx.L_SHOULDER else PoseIdx.R_SHOULDER
    val el = if (l) PoseIdx.L_ELBOW else PoseIdx.R_ELBOW
    val wr = if (l) PoseIdx.L_WRIST else PoseIdx.R_WRIST
    val ix = if (l) PoseIdx.L_INDEX else PoseIdx.R_INDEX
    val hp = if (l) PoseIdx.L_HIP else PoseIdx.R_HIP
    val p = if (sided) (if (l) "l_" else "r_") else ""
    val s = if (sided) (if (l) "L " else "R ") else ""
    val sd = if (sided) side else null
    return listOf(
        JointDef("${p}shoulder", "${s}Shoulder", hp, sh, el, Source.POSE, AngleMode.ANGLE, sd),
        JointDef("${p}elbow", "${s}Elbow", sh, el, wr, Source.POSE, AngleMode.FLEXION, sd),
        JointDef("${p}wrist", "${s}Wrist", el, wr, ix, Source.POSE, AngleMode.FLEXION, sd),
    )
}

private fun legJoints(side: Side, sided: Boolean = false): List<JointDef> {
    val l = side == Side.LEFT
    val sh = if (l) PoseIdx.L_SHOULDER else PoseIdx.R_SHOULDER
    val hp = if (l) PoseIdx.L_HIP else PoseIdx.R_HIP
    val kn = if (l) PoseIdx.L_KNEE else PoseIdx.R_KNEE
    val an = if (l) PoseIdx.L_ANKLE else PoseIdx.R_ANKLE
    val ft = if (l) PoseIdx.L_FOOT else PoseIdx.R_FOOT
    val p = if (sided) (if (l) "l_" else "r_") else ""
    val s = if (sided) (if (l) "L " else "R ") else ""
    val sd = if (sided) side else null
    return listOf(
        JointDef("${p}hip", "${s}Hip", sh, hp, kn, Source.POSE, AngleMode.FLEXION, sd),
        JointDef("${p}knee", "${s}Knee", hp, kn, an, Source.POSE, AngleMode.FLEXION, sd),
        JointDef("${p}ankle", "${s}Ankle", kn, an, ft, Source.POSE, AngleMode.OFFSET_90, sd),
    )
}

private fun handJoints(): List<JointDef> {
    val out = mutableListOf<JointDef>()
    // Thumb: MCP (2) and IP (3) as 3-point flexion, both ~0 for a straight thumb. The CMC (wrist-1-2) is dropped on
    // purpose: the thumb metacarpal never lines up with the wrist ray (it sits ~30-50° off even at rest), and its real
    // motion is opposition/abduction rather than flexion, so it only added a constant ~15° bias to the thumb channel.
    out += JointDef("thumb_mcp", "Thumb MCP", 1, 2, 3, Source.HAND, AngleMode.FLEXION)
    out += JointDef("thumb_ip", "Thumb IP", 2, 3, 4, Source.HAND, AngleMode.FLEXION)
    // Other fingers: MCP against the palm, PIP and DIP as 3-point flexion
    val bases = mapOf("index" to 5, "middle" to 9, "ring" to 13, "pinky" to 17)
    for ((name, base) in bases) {
        val cap = name.replaceFirstChar { it.uppercase() }
        out += JointDef("${name}_mcp", "$cap MCP", base, base + 1, base + 1, Source.HAND, AngleMode.PALM_FLEXION)
        out += JointDef("${name}_pip", "$cap PIP", base, base + 1, base + 2, Source.HAND, AngleMode.FLEXION)
        out += JointDef("${name}_dip", "$cap DIP", base + 1, base + 2, base + 3, Source.HAND, AngleMode.FLEXION)
    }
    return out
}

private val HAND_JOINTS = handJoints()
private val HAND_CHANNELS = listOf(
    Channel("thumb", "thumb", listOf("thumb_mcp", "thumb_ip")),
    Channel("index", "index", listOf("index_mcp", "index_pip", "index_dip")),
    Channel("middle", "middle", listOf("middle_mcp", "middle_pip", "middle_dip")),
    Channel("ring", "ring", listOf("ring_mcp", "ring_pip", "ring_dip")),
    Channel("pinky", "pinky", listOf("pinky_mcp", "pinky_pip", "pinky_dip")),
)

enum class BodyPart(val label: String, val labelTr: String, val side: Side?) {
    AUTO("Auto", "Otomatik", null),
    HAND_L("Hand L", "Sol el", Side.LEFT),
    HAND_R("Hand R", "Sağ el", Side.RIGHT),
    ARM_L("Arm L", "Sol kol", Side.LEFT),
    ARM_R("Arm R", "Sağ kol", Side.RIGHT),
    LEG_L("Leg L", "Sol bacak", Side.LEFT),
    LEG_R("Leg R", "Sağ bacak", Side.RIGHT),
    FULL_BODY("Full body", "Tüm vücut", null);

    val isHand get() = this == HAND_L || this == HAND_R
    val isArm get() = this == ARM_L || this == ARM_R
    val isLeg get() = this == LEG_L || this == LEG_R

    /** Long, human name used in cues ("Keep left hand in view"). */
    val longName: String
        get() = when (this) {
            AUTO -> "body part"
            HAND_L -> "left hand"; HAND_R -> "right hand"
            ARM_L -> "left arm"; ARM_R -> "right arm"
            LEG_L -> "left leg"; LEG_R -> "right leg"
            FULL_BODY -> "full body"
        }

    val joints: List<JointDef>
        get() = when (this) {
            AUTO -> emptyList()
            HAND_L, HAND_R -> HAND_JOINTS
            ARM_L -> armJoints(Side.LEFT); ARM_R -> armJoints(Side.RIGHT)
            LEG_L -> legJoints(Side.LEFT); LEG_R -> legJoints(Side.RIGHT)
            FULL_BODY -> listOf(Side.LEFT, Side.RIGHT).flatMap { s ->
                armJoints(s, sided = true).filter { !it.id.endsWith("wrist") } +
                    legJoints(s, sided = true).filter { !it.id.endsWith("ankle") }
            }
        }

    /** Calibration channels (what the guided protocol judges and the glove maps to). */
    val channels: List<Channel>
        get() = if (isHand) HAND_CHANNELS else joints.map { Channel(it.id, it.label.lowercase(), listOf(it.id)) }

    /** Pose landmark indices that must be visible for this part to count as "in view". */
    val poseLandmarks: List<Int>
        get() = when (this) {
            ARM_L -> listOf(11, 13, 15, 19, 23)
            ARM_R -> listOf(12, 14, 16, 20, 24)
            LEG_L -> listOf(11, 23, 25, 27, 31)
            LEG_R -> listOf(12, 24, 26, 28, 32)
            FULL_BODY -> listOf(11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28)
            else -> emptyList()
        }

    companion object {
        val SELECTABLE = entries.toList()
        val CONCRETE = listOf(HAND_L, HAND_R, ARM_L, ARM_R, LEG_L, LEG_R)
    }
}

object PartVisibility {
    const val MIN_VISIBILITY = 0.5f
    /** A hand whose bounding box is larger than this fraction of the frame counts as "close to the camera". */
    const val CLOSE_HAND_SIZE = 0.25f

    fun partInView(part: BodyPart, frame: TrackingFrame): Boolean = when {
        part == BodyPart.AUTO -> resolveAuto(frame) != null
        part.isHand -> frame.hand(part.side!!)?.let { it.score >= MIN_VISIBILITY && it.landmarks.size == 21 } == true
        else -> {
            val p = frame.pose
            p != null && part.poseLandmarks.all { i -> i < p.size && p[i].visibility >= MIN_VISIBILITY }
        }
    }

    fun visibleParts(frame: TrackingFrame): Set<BodyPart> =
        (BodyPart.CONCRETE + BodyPart.FULL_BODY).filter { partInView(it, frame) }.toSet()

    /** Mean visibility of the part's landmarks (hands: handedness score). */
    fun score(part: BodyPart, frame: TrackingFrame): Float = when {
        part.isHand -> frame.hand(part.side!!)?.score ?: 0f
        else -> {
            val p = frame.pose ?: return 0f
            val idx = part.poseLandmarks
            if (idx.isEmpty()) 0f else idx.map { if (it < p.size) p[it].visibility else 0f }.average().toFloat()
        }
    }

    fun handSize(h: HandResult): Float {
        val xs = h.landmarks.map { it.x }; val ys = h.landmarks.map { it.y }
        if (xs.isEmpty()) return 0f
        return maxOf(xs.max() - xs.min(), ys.max() - ys.min())
    }

    /**
     * AUTO mode: a hand close to the camera wins; otherwise the most visible pose part (all four limbs -> full body);
     * otherwise any detected hand. Null when nothing is in view.
     */
    fun resolveAuto(frame: TrackingFrame): BodyPart? {
        val hands = frame.hands.filter { it.score >= MIN_VISIBILITY && it.landmarks.size == 21 }
        val close = hands.filter { handSize(it) >= CLOSE_HAND_SIZE }.maxByOrNull { handSize(it) }
        if (close != null) return if (close.side == Side.LEFT) BodyPart.HAND_L else BodyPart.HAND_R
        val limbs = listOf(BodyPart.ARM_L, BodyPart.ARM_R, BodyPart.LEG_L, BodyPart.LEG_R)
        val inView = limbs.filter { partInView(it, frame) }
        if (inView.size == 4) return BodyPart.FULL_BODY
        inView.maxByOrNull { score(it, frame) }?.let { return it }
        val anyHand = hands.maxByOrNull { handSize(it) } ?: return null
        return if (anyHand.side == Side.LEFT) BodyPart.HAND_L else BodyPart.HAND_R
    }

    /** The concrete part to measure for a selection (AUTO resolved against the frame). */
    fun effective(selected: BodyPart, frame: TrackingFrame): BodyPart? =
        if (selected == BodyPart.AUTO) resolveAuto(frame) else selected
}
