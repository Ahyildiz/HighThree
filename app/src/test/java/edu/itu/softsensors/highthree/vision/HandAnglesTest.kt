package edu.itu.softsensors.highthree.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Synthetic hands in MediaPipe camera axes (x right, y down, z away from the camera, metres).
 * A right hand is held up, palm facing the camera (palm side = -z), fingers pointing up (-y), thumb at +x.
 */
class HandAnglesTest {

    private fun rad(d: Float) = Math.toRadians(d.toDouble()).toFloat()

    /** Point [len] from [from] along a finger direction: splay [s] in the palm plane, flexion [f] toward the palm (-z). */
    private fun step(from: Lm, len: Float, s: Float, f: Float) = Lm(
        from.x + len * sin(rad(s)) * cos(rad(f)),
        from.y - len * cos(rad(s)) * cos(rad(f)),
        from.z - len * sin(rad(f)),
    )

    /**
     * Right-hand geometry. [mcp] = finger -> MCP flexion, [pip]/[dip] extra bends (accumulated), splay per finger.
     * The palm is slightly cupped (MCPs not collinear) like a real hand.
     */
    private fun rightHand(
        mcp: Map<String, Float> = emptyMap(), pip: Map<String, Float> = emptyMap(),
        splay: Map<String, Float> = mapOf("index" to 12f, "middle" to 3f, "ring" to -8f, "pinky" to -20f),
    ): List<Lm> {
        val p = MutableList(21) { Lm(0f, 0f, 0f) }
        p[0] = Lm(0f, 0f, 0f)
        // thumb: straight ray up-right from near the wrist
        p[1] = Lm(0.025f, -0.02f, -0.005f)
        for (i in 2..4) p[i] = step(p[i - 1], 0.03f, 45f, 0f)
        val bases = mapOf("index" to 5, "middle" to 9, "ring" to 13, "pinky" to 17)
        val mcpPos = mapOf(
            "index" to Lm(0.03f, -0.09f, 0f), "middle" to Lm(0.008f, -0.095f, -0.006f),
            "ring" to Lm(-0.013f, -0.09f, -0.004f), "pinky" to Lm(-0.032f, -0.08f, 0f),
        )
        for ((name, b) in bases) {
            p[b] = mcpPos.getValue(name)
            val s = splay[name] ?: 0f
            var f = mcp[name] ?: 0f
            p[b + 1] = step(p[b], 0.045f, s, f)
            f += pip[name] ?: 0f
            p[b + 2] = step(p[b + 1], 0.025f, s, f)
            p[b + 3] = step(p[b + 2], 0.02f, s, f)
        }
        return p
    }

    private fun mirrorX(p: List<Lm>) = p.map { it.copy(x = -it.x) }

    /**
     * [world] is the PHYSICAL hand geometry as the camera saw it. MediaPipe delivers hand world landmarks as the mirror
     * image of that (measured on the phone, see HandResult.rightHandedGeometry), so the helper mirrors it the same way.
     */
    private fun frame(side: Side, world: List<Lm>, imageMirrored: Boolean = false): TrackingFrame {
        val mp = mirrorX(world)
        return TrackingFrame(hands = listOf(HandResult(side, 0.95f, mp, mp, imageMirrored)))
    }

    private fun channels(f: TrackingFrame, part: BodyPart): Map<String, Float> =
        JointAngles.channels(part, JointAngles.compute(part, f))

    @Test fun flatSplayedHandReadsZero() {
        val ch = channels(frame(Side.RIGHT, rightHand()), BodyPart.HAND_R)
        assertEquals(5, ch.size)
        for ((k, v) in ch) assertTrue("$k = $v should be ~0", abs(v) < 3f)
    }

    @Test fun wideSplayDoesNotLeakIntoMcp() {
        val j = JointAngles.compute(BodyPart.HAND_R, frame(Side.RIGHT, rightHand(splay = mapOf("index" to 30f, "pinky" to -40f))))
        assertEquals(0f, j.getValue("index_mcp"), 3f)
        assertEquals(0f, j.getValue("pinky_mcp"), 3f)
    }

    @Test fun indexMcp90OnlyIndexMoves() {
        val j = JointAngles.compute(BodyPart.HAND_R, frame(Side.RIGHT, rightHand(mcp = mapOf("index" to 90f))))
        assertEquals(90f, j.getValue("index_mcp"), 3f)
        assertEquals(0f, j.getValue("index_pip"), 3f) // phalanges stay straight
        for (f in listOf("middle", "ring", "pinky")) assertEquals(0f, j.getValue("${f}_mcp"), 3f)
        val ch = JointAngles.channels(BodyPart.HAND_R, j)
        assertEquals(30f, ch.getValue("index"), 3f) // channel = mean(MCP 90, PIP 0, DIP 0)
        for (f in listOf("thumb", "middle", "ring", "pinky")) assertEquals(0f, ch.getValue(f), 3f)
    }

    @Test fun fistIsPositive() {
        val all = mapOf("index" to 80f, "middle" to 85f, "ring" to 85f, "pinky" to 80f)
        val ch = channels(frame(Side.RIGHT, rightHand(mcp = all, pip = all)), BodyPart.HAND_R)
        for (f in listOf("index", "middle", "ring", "pinky")) assertTrue("$f = ${ch[f]}", ch.getValue(f) > 50f)
    }

    @Test fun leftHandGivesSameSigns() {
        val bend = mapOf("index" to 60f, "ring" to 30f)
        val r = JointAngles.compute(BodyPart.HAND_R, frame(Side.RIGHT, rightHand(mcp = bend)))
        val l = JointAngles.compute(BodyPart.HAND_L, frame(Side.LEFT, mirrorX(rightHand(mcp = bend))))
        for (k in r.keys) assertEquals(k, r.getValue(k), l.getValue(k), 0.01f)
        assertEquals(60f, l.getValue("index_mcp"), 3f)
    }

    @Test fun rightHandSeenInMirrorGivesSameSigns() {
        // a selfie (mirrored) image of a right hand: left-handed geometry, side RIGHT, imageMirrored = true
        val bend = mapOf("middle" to 45f)
        val m = JointAngles.compute(BodyPart.HAND_R, frame(Side.RIGHT, mirrorX(rightHand(mcp = bend)), imageMirrored = true))
        assertEquals(45f, m.getValue("middle_mcp"), 3f)
    }

    @Test fun curlSignCheck() {
        val bend = mapOf("index" to 40f, "middle" to 40f, "ring" to 40f, "pinky" to 40f)
        val r = rightHand(mcp = bend, pip = bend)
        assertTrue(JointAngles.curlAlongNormal(r, rightHanded = true) > 0.1f)
        assertTrue(JointAngles.curlAlongNormal(mirrorX(r), rightHanded = false) > 0.1f)
        assertTrue(JointAngles.curlAlongNormal(r, rightHanded = false) < -0.1f) // wrong chirality is detectable
        assertEquals(0f, JointAngles.curlAlongNormal(rightHand(), rightHanded = true), 0.02f)
    }

    @Test fun hyperextensionIsNegative() {
        val j = JointAngles.compute(BodyPart.HAND_R, frame(Side.RIGHT, rightHand(mcp = mapOf("index" to -20f))))
        assertEquals(-20f, j.getValue("index_mcp"), 3f)
    }

    @Test fun thumbChannelIsMcpAndIpOnly() {
        assertEquals(listOf("thumb_mcp", "thumb_ip"), BodyPart.HAND_R.channels.first { it.id == "thumb" }.jointIds)
        assertFalse(BodyPart.HAND_R.joints.any { it.id == "thumb_cmc" })
        assertEquals(14, BodyPart.HAND_R.joints.size)
    }

    @Test fun twoPointCalibrationMapsOpenAndFist() {
        val cal = JointCal(open = 40f, fist = 60f)
        assertEquals(0f, HandCalibration.value(40f, cal, 70f), 1e-4f)          // open -> 0
        assertEquals(70f, HandCalibration.value(60f, cal, 70f), 1e-4f)         // fist -> anatomical
        assertEquals(35f, HandCalibration.value(50f, cal, 70f), 1e-4f)         // linear in between
        assertEquals(HandCalibration.CLAMP_MIN, HandCalibration.value(0f, cal, 70f), 1e-4f)
        // the upper clamp is anatomical + OVERSHOOT (was a flat CLAMP_MAX = 120)
        assertEquals(70f + HandCalibration.OVERSHOOT, HandCalibration.value(200f, cal, 70f), 1e-4f)
        // a tiny span is widened to MIN_SPAN instead of amplifying noise
        assertEquals(10f / HandCalibration.MIN_SPAN * 85f, HandCalibration.value(15f, JointCal(5f, 7f), 85f), 1e-3f)
        assertEquals(85f, HandCalibration.anatomicalFist("ring_mcp"), 0f)
        assertEquals(100f, HandCalibration.anatomicalFist("index_pip"), 0f)
        assertEquals(70f, HandCalibration.anatomicalFist("pinky_dip"), 0f)
        assertEquals(50f, HandCalibration.anatomicalFist("thumb_mcp"), 0f)
        assertEquals(75f, HandCalibration.anatomicalFist("thumb_ip"), 0f)
    }

    @Test fun userValuesOverrideDefaultsPerJoint() {
        val eff = HandCalibration.effective(mapOf("index_dip" to 30f), mapOf("index_dip" to 80f, "bad" to 1f))
        assertEquals(JointCal(30f, 80f), eff.getValue("index_dip"))
        assertEquals(HandCalibration.DEFAULTS.getValue("ring_pip"), eff.getValue("ring_pip"))
        assertFalse(eff.containsKey("bad"))
        assertEquals(14, HandCalibration.DEFAULTS.size)
        assertEquals(BodyPart.HAND_R.joints.map { it.id }.toSet(), HandCalibration.DEFAULTS.keys)
        assertFalse(HandCalibration.capture(mapOf("x" to Float.NaN)).containsKey("x"))
        assertEquals("HAND_L", HandCalibration.key(BodyPart.HAND_L)); assertEquals(null, HandCalibration.key(BodyPart.ARM_L))
    }

    @Test fun processorAppliesCalibrationToHandValuesAndChannels() {
        val p = AngleProcessor(Smoothing.MEDIUM)
        val f = frame(Side.RIGHT, rightHand(mcp = mapOf("index" to 15f), pip = mapOf("index" to 6f)))
        val first = p.process(BodyPart.HAND_R, f)
        // this exact hand as the user's "open" point -> every value ~0
        // (built directly, not via effective(): the synthetic hand's DIPs sit > 35° from the recorded default open
        //  points, which HandCalibration.validate would rightly reject for a real user)
        val cal = HandCalibration.capture(first.rawValues).mapValues { JointCal(it.value, it.value + 50f) }
        val s = p.process(BodyPart.HAND_R, f.copy(timestampMs = 33), cal)
        for ((k, v) in s.values) assertEquals(k, 0f, v, 0.5f)
        for ((k, v) in s.channels) assertEquals(k, 0f, v, 0.5f)
        assertEquals(15f, s.rawValues.getValue("index_mcp"), 0.5f)
    }
}
