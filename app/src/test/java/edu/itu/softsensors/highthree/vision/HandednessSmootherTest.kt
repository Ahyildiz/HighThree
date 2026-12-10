package edu.itu.softsensors.highthree.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HandednessSmootherTest {
    private fun hand(side: Side, x: Float, y: Float = 0.5f, score: Float = 0.9f) =
        HandResult(side, score, landmarks = List(21) { Lm(x + it * 0.001f, y + it * 0.002f, 0f) }, world = emptyList())

    @Test fun singleFlipIsIgnored() {
        val s = HandednessSmoother()
        repeat(10) { assertEquals(Side.LEFT, s.update(listOf(hand(Side.LEFT, 0.4f))).single().side) }
        // MediaPipe flickers to RIGHT for 3 frames: output stays LEFT
        repeat(3) { assertEquals(Side.LEFT, s.update(listOf(hand(Side.RIGHT, 0.41f))).single().side) }
        repeat(3) { assertEquals(Side.LEFT, s.update(listOf(hand(Side.LEFT, 0.42f))).single().side) }
    }

    @Test fun sustainedChangeEventuallySwitches() {
        val s = HandednessSmoother(window = 10, switchShare = 0.7f)
        repeat(10) { s.update(listOf(hand(Side.LEFT, 0.4f))) }
        val out = (1..10).map { s.update(listOf(hand(Side.RIGHT, 0.4f))).single().side }
        assertEquals(Side.LEFT, out.first())
        assertEquals(Side.RIGHT, out.last())
        // switched once (no back-and-forth)
        assertEquals(1, out.zipWithNext().count { (a, b) -> a != b })
    }

    @Test fun lowScoreVotesDoNotCount() {
        val s = HandednessSmoother(minScore = 0.6f)
        repeat(5) { s.update(listOf(hand(Side.RIGHT, 0.5f))) }
        repeat(20) { assertEquals(Side.RIGHT, s.update(listOf(hand(Side.LEFT, 0.5f, score = 0.3f))).single().side) }
    }

    @Test fun firstFrameUsesRawLabel() {
        val s = HandednessSmoother()
        assertEquals(Side.RIGHT, s.update(listOf(hand(Side.RIGHT, 0.5f))).single().side)
    }

    @Test fun twoHandsKeepTheirOwnSides() {
        val s = HandednessSmoother()
        repeat(10) { s.update(listOf(hand(Side.LEFT, 0.2f), hand(Side.RIGHT, 0.8f))) }
        // both flicker to LEFT for a frame, order swapped in the result list
        val out = s.update(listOf(hand(Side.LEFT, 0.81f), hand(Side.LEFT, 0.21f)))
        assertEquals(Side.RIGHT, out[0].side)
        assertEquals(Side.LEFT, out[1].side)
    }

    @Test fun twoNewHandsSameLabelGetResolved() {
        val s = HandednessSmoother()
        val out = s.update(listOf(hand(Side.RIGHT, 0.2f), hand(Side.RIGHT, 0.8f)))
        assertNotEquals(out[0].side, out[1].side)
    }

    @Test fun lostTrackIsForgotten() {
        val s = HandednessSmoother(maxMissed = 3)
        repeat(10) { s.update(listOf(hand(Side.LEFT, 0.4f))) }
        repeat(5) { s.update(emptyList()) }
        assertEquals(0, s.trackCount)
        // a new hand in the same place starts fresh: its own label wins once it is confirmed (3 votes)
        val out = (1..4).map { s.update(listOf(hand(Side.RIGHT, 0.4f))).single().side }
        assertEquals(listOf(Side.LEFT, Side.LEFT, Side.RIGHT, Side.RIGHT), out)
    }

    @Test fun reEnteringHandWithTwoMislabelledFramesKeepsItsSide() {
        // live_joints_check2.csv ~64.3 s: the left hand re-enters at the frame edge after a gap, MediaPipe labels the
        // first 2 frames RIGHT (scores 0.98 / 0.92), then LEFT again
        val s = HandednessSmoother()
        repeat(30) { s.update(listOf(hand(Side.LEFT, 0.5f))) }
        repeat(20) { s.update(emptyList()) }
        val labels = listOf(Side.RIGHT, Side.RIGHT, Side.LEFT, Side.LEFT, Side.LEFT, Side.LEFT)
        val xs = listOf(0.70f, 0.79f, 0.76f, 0.76f, 0.76f, 0.76f)
        val out = labels.indices.map { i -> s.update(listOf(hand(labels[i], xs[i], y = 0.9f, score = 0.95f))).single().side }
        assertEquals(List(6) { Side.LEFT }, out)
    }

    @Test fun mirrorCorrectionAppliedOnce() {
        // mirrored (front camera) frames: label as-is; un-mirrored (back camera): swapped
        assertEquals(Side.LEFT, HandednessSmoother.anatomicalSide("Left", imageMirrored = true))
        assertEquals(Side.RIGHT, HandednessSmoother.anatomicalSide("Right", imageMirrored = true))
        assertEquals(Side.RIGHT, HandednessSmoother.anatomicalSide("Left", imageMirrored = false))
        assertEquals(Side.LEFT, HandednessSmoother.anatomicalSide("Right", imageMirrored = false))
        // the smoother never re-flips a single hand's (already corrected) side
        val s = HandednessSmoother()
        repeat(15) { assertEquals(Side.LEFT, s.update(listOf(hand(Side.LEFT, 0.5f))).single().side) }
    }

    // ---- live side + geometry rule per camera facing

    @Test fun liveSideFrontCameraSwapsLabel() {
        // Measured recording: left hand, front camera, MediaPipe said "Right"
        assertEquals(Side.LEFT, HandednessSmoother.liveSide("Right", frontCamera = true))
        assertEquals(Side.RIGHT, HandednessSmoother.liveSide("Left", frontCamera = true))
    }

    @Test fun liveSideBackCameraKeepsLabel() {
        // user report 2026-12-10: back camera, left hand, MediaPipe said "Left" (was shown as Hand R)
        assertEquals(Side.LEFT, HandednessSmoother.liveSide("Left", frontCamera = false))
        assertEquals(Side.RIGHT, HandednessSmoother.liveSide("Right", frontCamera = false))
    }

    @Test fun swapOverrideFlipsSideForBothCameras() {
        for (front in listOf(true, false)) for (label in listOf("Left", "Right")) {
            assertEquals(
                HandednessSmoother.opposite(HandednessSmoother.liveSide(label, front)),
                HandednessSmoother.liveSide(label, front, swapOverride = true),
            )
        }
    }

    @Test fun geometryFollowsRawLabelWhateverSideIsShown() {
        val w = List(21) { Lm(0f, 0f, 0f) }
        for (front in listOf(true, false)) for (swap in listOf(false, true)) for (label in listOf("Left", "Right")) {
            val side = HandednessSmoother.liveSide(label, front, swap)
            val h = HandResult(side, 0.9f, w, w, imageMirrored = false, geometryRight = HandednessSmoother.geometryRight(label))
            // identical to the pre-fix front-camera geometry (side = opposite(label), imageMirrored = false)
            val before = HandResult(HandednessSmoother.anatomicalSide(label, imageMirrored = false), 0.9f, w, w, imageMirrored = false)
            assertEquals("front=$front swap=$swap label=$label", before.rightHandedGeometry, h.rightHandedGeometry)
            // and the smoother relabelling the side never changes it
            assertEquals(h.rightHandedGeometry, h.copy(side = HandednessSmoother.opposite(side)).rightHandedGeometry)
        }
        // self-test selfie images: label as-is, geometry unchanged from the old (side==RIGHT)==imageMirrored rule
        for (label in listOf("Left", "Right")) {
            val side = HandednessSmoother.anatomicalSide(label, imageMirrored = true)
            assertEquals(HandResult(side, 0.9f, w, w, true).rightHandedGeometry,
                HandResult(side, 0.9f, w, w, true, HandednessSmoother.geometryRight(label)).rightHandedGeometry)
        }
    }
}
