package edu.itu.softsensors.highthree.vision

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.sqrt

/**
 * Lab tool: one CSV row per ~100 ms while Track is open and a hand is measured. Pure Kotlin; the app side
 * ([edu.itu.softsensors.highthree.LiveJointLogger]) keeps the last ~2 min and writes `live_joints.csv`.
 *
 * Columns: wall/mono time, part, side, handedness score, mirror flags; the 14 raw joints (unsmoothed, before tare
 * and clamp); the 5 raw channels; the 5 displayed channels (smoothed + tare + clamp); palm normal in camera coords
 * (x right, y down, z away) and how far it is from facing the camera; per finger the 2D image-plane bend
 * (MCP->PIP vs PIP->TIP, thumb 2->3 vs 3->4) in pixels-correct aspect; then all 21 world (xyz) and image (xy)
 * landmarks so frames can be replayed as test fixtures (landmarks only, no images).
 */
object LiveJointLog {
    private val FINGERS = listOf("thumb" to 1, "index" to 5, "middle" to 9, "ring" to 13, "pinky" to 17)
    private val JOINTS = BodyPart.HAND_R.joints.map { it.id }
    private val CHANNELS = BodyPart.HAND_R.channels.map { it.id }

    val header: String = (
        listOf("t_wall_ms", "t_mono_ms", "part", "side", "score", "image_mirrored", "right_geom") +
            JOINTS.map { "raw_$it" } + CHANNELS.map { "ch_$it" } + CHANNELS.map { "disp_$it" } +
            listOf("palm_nx", "palm_ny", "palm_nz", "palm_off_camera_deg") +
            FINGERS.map { "bend2d_${it.first}" } +
            (0 until 21).flatMap { listOf("w${it}x", "w${it}y", "w${it}z") } +
            (0 until 21).flatMap { listOf("i${it}x", "i${it}y") }
        ).joinToString(",")

    /** 2D bend at the middle of a finger in image pixels: angle between (b-a) and (c-b); 0 = straight. */
    fun bend2d(p: List<Lm>, a: Int, b: Int, c: Int, w: Float, h: Float): Float {
        val ux = (p[b].x - p[a].x) * w; val uy = (p[b].y - p[a].y) * h
        val vx = (p[c].x - p[b].x) * w; val vy = (p[c].y - p[b].y) * h
        val nu = sqrt(ux * ux + uy * uy); val nv = sqrt(vx * vx + vy * vy)
        if (nu < 1e-6f || nv < 1e-6f) return Float.NaN
        val cos = ((ux * vx + uy * vy) / (nu * nv)).coerceIn(-1f, 1f)
        return (acos(cos.toDouble()) * 180 / PI).toFloat()
    }

    /** Angle between the palm normal and the direction toward the camera (-z): 0 = palm squarely facing the camera. */
    fun palmOffCameraDeg(n: FloatArray): Float =
        (acos((-n[2]).coerceIn(-1f, 1f).toDouble()) * 180 / PI).toFloat()

    private fun f(v: Float?) = if (v == null || v.isNaN()) "" else "%.2f".format(java.util.Locale.ROOT, v)
    private fun f4(v: Float) = "%.4f".format(java.util.Locale.ROOT, v)

    fun row(
        wallMs: Long, monoMs: Long, part: BodyPart, hand: HandResult, displayed: Map<String, Float>,
        imageW: Int, imageH: Int,
    ): String {
        val one = TrackingFrame(hands = listOf(hand))
        val raw = JointAngles.compute(part, one)
        val ch = JointAngles.channels(part, raw)
        val world = hand.world.ifEmpty { hand.landmarks }
        val n = JointAngles.palmFrame(world, hand.rightHandedGeometry)?.first
        val img = hand.landmarks
        val w = imageW.coerceAtLeast(1).toFloat(); val h = imageH.coerceAtLeast(1).toFloat()
        val bends = FINGERS.map { (_, b) ->
            if (img.size < 21) Float.NaN
            else if (b == 1) bend2d(img, 2, 3, 4, w, h) // thumb: MCP->IP vs IP->TIP
            else bend2d(img, b, b + 1, b + 3, w, h)     // MCP->PIP vs PIP->TIP
        }
        val cells = ArrayList<String>(200)
        cells += wallMs.toString(); cells += monoMs.toString(); cells += part.name; cells += hand.side.name
        cells += f(hand.score); cells += hand.imageMirrored.toString(); cells += hand.rightHandedGeometry.toString()
        JOINTS.forEach { cells += f(raw[it]) }
        CHANNELS.forEach { cells += f(ch[it]) }
        CHANNELS.forEach { cells += f(displayed[it]) }
        if (n != null) { cells += f4(n[0]); cells += f4(n[1]); cells += f4(n[2]); cells += f(palmOffCameraDeg(n)) }
        else repeat(4) { cells += "" }
        bends.forEach { cells += f(it) }
        for (i in 0 until 21) {
            val p = world.getOrNull(i)
            if (p == null) repeat(3) { cells += "" } else { cells += f4(p.x); cells += f4(p.y); cells += f4(p.z) }
        }
        for (i in 0 until 21) {
            val p = img.getOrNull(i)
            if (p == null) repeat(2) { cells += "" } else { cells += f4(p.x); cells += f4(p.y) }
        }
        return cells.joinToString(",")
    }
}
