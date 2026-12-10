package edu.itu.softsensors.highthree.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveJointLogTest {
    @Test fun bend2d() {
        val p = listOf(Lm(0f, 0f, 0f), Lm(0f, 0.1f, 0f), Lm(0f, 0.2f, 0f), Lm(0.1f, 0.1f, 0f))
        assertEquals(0f, LiveJointLog.bend2d(p, 0, 1, 2, 640f, 480f), 1e-3f)
        assertEquals(90f, LiveJointLog.bend2d(p, 0, 1, 3, 100f, 100f), 1e-3f)
    }

    @Test fun palmOffCamera() {
        assertEquals(0f, LiveJointLog.palmOffCameraDeg(floatArrayOf(0f, 0f, -1f)), 1e-3f)
        assertEquals(90f, LiveJointLog.palmOffCameraDeg(floatArrayOf(1f, 0f, 0f)), 1e-3f)
    }

    @Test fun rowMatchesHeader() {
        val pts = List(21) { i -> Lm(0.3f + i * 0.01f, 0.5f - i * 0.015f, i * 0.001f) }
        val h = HandResult(Side.RIGHT, 0.97f, pts, pts)
        val row = LiveJointLog.row(1L, 2L, BodyPart.HAND_R, h, mapOf("index" to 3f), 480, 640)
        val nHeader = LiveJointLog.header.split(",").size
        assertEquals(nHeader, row.split(",").size)
        assertTrue(LiveJointLog.header.startsWith("t_wall_ms,t_mono_ms,part,side,score"))
        assertTrue(row.contains("HAND_R,RIGHT,0.97"))
        assertEquals(7 + 14 + 5 + 5 + 4 + 5 + 63 + 42, nHeader)
    }
}
