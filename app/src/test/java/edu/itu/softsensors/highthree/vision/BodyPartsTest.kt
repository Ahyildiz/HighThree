package edu.itu.softsensors.highthree.vision

import edu.itu.softsensors.highthree.ui.overlay.Ghosts
import edu.itu.softsensors.highthree.ui.overlay.OverlayGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyPartsTest {
    private fun hand(side: Side, size: Float, score: Float = 0.9f) = HandResult(
        side, score,
        landmarks = List(21) { i -> Lm(0.5f + (i % 5) * size / 4f, 0.5f + (i / 5) * size / 4f, 0f) },
        world = List(21) { i -> Lm(i * 0.01f, (i % 3) * 0.01f, 0f) },
    )

    private fun pose(visible: Set<Int>) = List(33) { i -> Lm(0.5f, i / 33f, 0f, if (i in visible) 0.9f else 0.1f) }

    @Test fun jointsDefinedPerPart() {
        assertEquals(listOf("shoulder", "elbow", "wrist"), BodyPart.ARM_L.joints.map { it.id })
        assertEquals(listOf("hip", "knee", "ankle"), BodyPart.LEG_R.joints.map { it.id })
        assertEquals(8, BodyPart.FULL_BODY.joints.size)
        assertEquals(5, BodyPart.HAND_R.channels.size)
        assertEquals(3, BodyPart.ARM_R.channels.size)
    }

    @Test fun visibilityThreshold() {
        val f = TrackingFrame(pose = pose(BodyPart.ARM_L.poseLandmarks.toSet()))
        assertTrue(PartVisibility.partInView(BodyPart.ARM_L, f))
        assertTrue(!PartVisibility.partInView(BodyPart.ARM_R, f))
        assertEquals(setOf(BodyPart.ARM_L), PartVisibility.visibleParts(f))
    }

    @Test fun autoPrefersCloseHand() {
        val all = (0 until 33).toSet()
        val f = TrackingFrame(pose = pose(all), hands = listOf(hand(Side.RIGHT, 0.4f)))
        assertEquals(BodyPart.HAND_R, PartVisibility.resolveAuto(f))
        val far = f.copy(hands = listOf(hand(Side.LEFT, 0.05f)))
        assertEquals(BodyPart.FULL_BODY, PartVisibility.resolveAuto(far))
        val onlyFarHand = TrackingFrame(hands = listOf(hand(Side.LEFT, 0.05f)))
        assertEquals(BodyPart.HAND_L, PartVisibility.resolveAuto(onlyFarHand))
        assertNull(PartVisibility.resolveAuto(TrackingFrame()))
    }

    @Test fun autoPicksMostVisibleLimb() {
        val f = TrackingFrame(pose = pose(BodyPart.LEG_R.poseLandmarks.toSet()))
        assertEquals(BodyPart.LEG_R, PartVisibility.resolveAuto(f))
    }

    @Test fun lowScoreHandNotInView() {
        val f = TrackingFrame(hands = listOf(hand(Side.LEFT, 0.3f, score = 0.3f)))
        assertTrue(!PartVisibility.partInView(BodyPart.HAND_L, f))
    }

    @Test fun overlayMapperFillCenter() {
        // 480x640 image into a 1080x1080 view: scale = max(2.25, 1.6875) = 2.25, image height 1440 -> crop 180 top/bottom
        val m = OverlayGeometry.Mapper(480, 640, 1080f, 1080f, flipX = false)
        val p = m.map(0.5f, 0.5f)
        assertEquals(540f, p.x, 0.01f); assertEquals(540f, p.y, 0.01f)
        assertEquals(-180f, m.map(0f, 0f).y, 0.01f)
        val flipped = OverlayGeometry.Mapper(480, 640, 1080f, 1080f, flipX = true)
        assertEquals(1080f, flipped.map(0f, 0.5f).x, 0.01f)
    }

    @Test fun overlayHighlightsSelectedHand() {
        val f = TrackingFrame(hands = listOf(hand(Side.RIGHT, 0.3f), hand(Side.LEFT, 0.3f)), imageWidth = 480, imageHeight = 640)
        val m = OverlayGeometry.build(f, BodyPart.HAND_R, mapOf("index" to 42f), true, 1080f, 1440f, false, Ghosts.hand(emptyMap(), Side.RIGHT))
        assertEquals(42, m.segs.size)
        assertEquals(21, m.segs.count { it.accent })
        assertEquals(1, m.labels.size)
        assertEquals(21, m.ghost.size)
    }

    @Test fun latencyStats() {
        val s = LatencyStats()
        (1..100).forEach { s.add(it.toFloat()) }
        assertEquals(50.5f, s.avg(), 0.01f)
        assertEquals(95f, s.p95(), 0.01f)
        val r = RateMeter()
        (0..30).forEach { r.tick(it * 100L) }
        assertEquals(10f, r.rate(), 0.01f)
    }
}
