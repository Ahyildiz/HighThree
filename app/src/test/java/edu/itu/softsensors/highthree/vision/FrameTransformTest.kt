package edu.itu.softsensors.highthree.vision

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameTransformTest {
    private fun check(exp: Pair<Float, Float>, got: Pair<Float, Float>) {
        assertEquals(exp.first, got.first, 1e-6f); assertEquals(exp.second, got.second, 1e-6f)
    }

    @Test fun rotations() {
        // a point near the raw top-left corner
        check(0.1f to 0.2f, FrameTransform.toUpright(0.1f, 0.2f, 0, false))
        check(0.8f to 0.1f, FrameTransform.toUpright(0.1f, 0.2f, 90, false))   // CW 90: top-left -> top-right
        check(0.9f to 0.8f, FrameTransform.toUpright(0.1f, 0.2f, 180, false))
        check(0.2f to 0.9f, FrameTransform.toUpright(0.1f, 0.2f, 270, false))  // CW 270: top-left -> bottom-left
        check(0.8f to 0.1f, FrameTransform.toUpright(0.1f, 0.2f, -270, false))
    }

    @Test fun mirrorAfterRotation() {
        check(0.2f to 0.1f, FrameTransform.toUpright(0.1f, 0.2f, 90, true))
        check(0.9f to 0.2f, FrameTransform.toUpright(0.1f, 0.2f, 0, true))
    }

    @Test fun uprightSize() {
        assertEquals(480 to 640, FrameTransform.uprightSize(640, 480, 90))
        assertEquals(640 to 480, FrameTransform.uprightSize(640, 480, 180))
        assertEquals(480 to 640, FrameTransform.uprightSize(640, 480, 270))
    }

    @Test fun keepsZAndVisibility() {
        val lm = FrameTransform.toUpright(Lm(0.1f, 0.2f, -0.3f, 0.7f), 90, false)
        assertEquals(-0.3f, lm.z, 0f); assertEquals(0.7f, lm.visibility, 0f)
    }
}
