package edu.itu.softsensors.highthree.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

class JointAnglesTest {
    private val eps = 1e-3f

    @Test fun rightAngleIs90() {
        assertEquals(90f, JointAngles.angleDeg(Lm(1f, 0f, 0f), Lm(0f, 0f, 0f), Lm(0f, 1f, 0f)), eps)
    }

    @Test fun straightIs180() {
        assertEquals(180f, JointAngles.angleDeg(Lm(-1f, 0f, 0f), Lm(0f, 0f, 0f), Lm(2f, 0f, 0f)), eps)
    }

    @Test fun angleIs3D() {
        // rays along x and z -> 90 even though both have y = 0
        assertEquals(90f, JointAngles.angleDeg(Lm(1f, 0f, 0f), Lm(0f, 0f, 0f), Lm(0f, 0f, 3f)), eps)
        assertEquals(45f, JointAngles.angleDeg(Lm(1f, 0f, 0f), Lm(0f, 0f, 0f), Lm(1f, 1f, 0f)), eps)
    }

    @Test fun degenerateIsNaN() {
        assertTrue(JointAngles.angleDeg(Lm(0f, 0f, 0f), Lm(0f, 0f, 0f), Lm(1f, 0f, 0f)).isNaN())
    }

    @Test fun flexion() {
        assertEquals(0f, JointAngles.flexion(180f), eps)
        assertEquals(90f, JointAngles.flexion(90f), eps)
        assertEquals(135f, JointAngles.flexion(45f), eps)
        assertEquals(30f, JointAngles.apply(AngleMode.OFFSET_90, 120f), eps)
        assertEquals(120f, JointAngles.apply(AngleMode.ANGLE, 120f), eps)
    }

    private fun poseWith(vararg pts: Pair<Int, Lm>): List<Lm> {
        val l = MutableList(33) { Lm(0f, 0f, 0f, 0.99f) }
        for ((i, p) in pts) l[i] = p
        return l
    }

    @Test fun elbowFlexionFromPose() {
        // shoulder above elbow, wrist straight out -> elbow flexion 90
        val pose = poseWith(
            PoseIdx.L_SHOULDER to Lm(0f, 0f, 0f, 1f), PoseIdx.L_ELBOW to Lm(0f, 1f, 0f, 1f),
            PoseIdx.L_WRIST to Lm(1f, 1f, 0f, 1f), PoseIdx.L_INDEX to Lm(2f, 1f, 0f, 1f),
            PoseIdx.L_HIP to Lm(0.5f, 2f, 0f, 1f),
        )
        val f = TrackingFrame(pose = pose, poseWorld = pose)
        val a = JointAngles.compute(BodyPart.ARM_L, f)
        assertEquals(90f, a.getValue("elbow"), 0.01f)
        assertEquals(0f, a.getValue("wrist"), 0.01f) // straight wrist
    }

    @Test fun invisibleLandmarksAreSkipped() {
        val pose = poseWith(PoseIdx.L_ELBOW to Lm(0f, 1f, 0f, 0.1f))
        val a = JointAngles.compute(BodyPart.ARM_L, TrackingFrame(pose = pose, poseWorld = pose))
        assertFalse(a.containsKey("elbow"))
    }

    @Test fun handChannelsAverageFingerJoints() {
        val joints = BodyPart.HAND_R.joints.associate { it.id to 30f }.toMutableMap()
        joints["index_mcp"] = 0f; joints["index_pip"] = 60f; joints["index_dip"] = 30f
        val ch = JointAngles.channels(BodyPart.HAND_R, joints)
        assertEquals(5, ch.size)
        assertEquals(30f, ch.getValue("index"), eps)
        assertEquals(14, BodyPart.HAND_L.joints.size)
    }

    @Test fun oneEuroConvergesToConstant() {
        val f = OneEuroFilter(1.0, 0.02)
        var out = 0.0
        f.filter(0.0, 0.0)
        for (i in 1..300) out = f.filter(50.0, i / 30.0)
        assertEquals(50.0, out, 0.01)
    }

    @Test fun oneEuroSmoothsNoise() {
        val f = OneEuroFilter(1.0, 0.0)
        val rnd = java.util.Random(1)
        var rawVar = 0.0; var filtVar = 0.0; var n = 0
        for (i in 0 until 600) {
            val raw = 90.0 + rnd.nextGaussian() * 5.0
            val y = f.filter(raw, i / 30.0)
            if (i > 60) { rawVar += (raw - 90) * (raw - 90); filtVar += (y - 90) * (y - 90); n++ }
        }
        assertTrue("filtered variance ${filtVar / n} should be < raw ${rawVar / n} / 3", filtVar < rawVar / 3)
    }

    @Test fun oneEuroFollowsFastMotionWithBeta() {
        // with beta the filter lags less on a fast ramp than without
        fun lag(beta: Double): Double {
            val f = OneEuroFilter(0.5, beta)
            var y = 0.0
            for (i in 0..30) y = f.filter(i * 5.0, i / 30.0)
            return 150.0 - y
        }
        assertTrue(lag(0.1) < lag(0.0))
    }

    @Test fun romTracker() {
        val r = RomTracker()
        assertFalse(r.hasData)
        listOf(10f, 50f, -5f, 30f, Float.NaN).forEach(r::update)
        assertEquals(-5f, r.min, eps); assertEquals(50f, r.max, eps); assertEquals(55f, r.range, eps)
        r.reset(); assertFalse(r.hasData)
    }

    @Test fun angleProcessorSmoothsAndTracksRom() {
        val p = AngleProcessor(Smoothing.MEDIUM)
        var snap: AngleSnapshot? = null
        for (i in 0 until 60) {
            val bend = 45f + 30f * sin(i / 10f)
            val rad = Math.toRadians(bend.toDouble())
            val pose = poseWith(
                PoseIdx.L_SHOULDER to Lm(0f, 0f, 0f, 1f), PoseIdx.L_ELBOW to Lm(0f, 1f, 0f, 1f),
                PoseIdx.L_WRIST to Lm(sin(rad).toFloat(), 1f + kotlin.math.cos(rad).toFloat(), 0f, 1f),
                PoseIdx.L_INDEX to Lm(0f, 3f, 0f, 1f), PoseIdx.L_HIP to Lm(0.2f, 2f, 0f, 1f),
            )
            snap = p.process(BodyPart.ARM_L, TrackingFrame(timestampMs = i * 33L, pose = pose, poseWorld = pose))
        }
        val rom = snap!!.rom.getValue("elbow")
        assertTrue(rom.max > rom.min + 20f)
        assertTrue(abs(snap.values.getValue("elbow")) <= 180f)
        // part change resets state
        val s2 = p.process(null, TrackingFrame())
        assertTrue(s2.values.isEmpty())
    }
}
