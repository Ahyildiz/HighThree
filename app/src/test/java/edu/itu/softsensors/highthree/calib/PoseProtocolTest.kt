package edu.itu.softsensors.highthree.calib

import edu.itu.softsensors.highthree.vision.BodyPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PoseProtocolTest {
    private var t = 0L
    private val dt = 33L

    /** Feed [ms] worth of frames with values = target midpoints of the current step (+ [override]). */
    private fun feed(p: PoseProtocol, ms: Long, override: Map<String, Float?> = emptyMap(), inView: Boolean = true): ProtoState {
        var s: ProtoState = p.state
        val end = t + ms
        while (t < end) {
            t += dt
            val cap = p.state as? ProtoState.Capturing ?: return p.state
            val vals = HashMap<String, Float>()
            for (tg in p.step(cap.stepIndex).targets) vals[tg.channelId] = tg.mid
            for ((k, v) in override) if (v == null) vals.remove(k) else vals[k] = v
            s = p.update(t, vals, inView)
        }
        return s
    }

    private fun capturing(p: PoseProtocol) = p.state as? ProtoState.Capturing ?: fail("expected Capturing, got ${p.state}") as Nothing

    @Test fun protocolsHaveFivePoses() {
        for (part in BodyPart.CONCRETE) assertEquals(part.name, 5, Protocols.forPart(part).size)
        assertTrue(Protocols.forPart(BodyPart.FULL_BODY).isEmpty())
    }

    @Test fun straightHandPassesOpenAndReopen() {
        val steps = Protocols.forPart(BodyPart.HAND_R)
        val straight = mapOf("thumb" to -8f, "index" to 29f, "middle" to -3f, "ring" to -8f, "pinky" to 2f)
        for (id in listOf("open", "reopen")) {
            val step = steps.first { it.id == id }
            for (tg in step.targets) {
                assertTrue("$id ${tg.channelId}", straight.getValue(tg.channelId) in tg)
                assertTrue("$id ${tg.channelId} 55 must fail", 55f !in tg)
            }
        }
        // the whole open step captures with those values
        val p = PoseProtocol(BodyPart.HAND_R); t = 0; p.start(t)
        feed(p, 1700, straight)
        assertEquals(1, capturing(p).stepIndex)
    }

    @Test fun holdCapturesAfterStableHold() {
        val p = PoseProtocol(BodyPart.HAND_R); t = 0; p.start(t)
        feed(p, 1000)
        assertEquals(0, capturing(p).stepIndex)
        assertTrue(capturing(p).holdProgress in 0.5f..0.9f)
        feed(p, 700)
        assertEquals(1, capturing(p).stepIndex) // advanced to "fist"
    }

    @Test fun unstableNeverCaptures() {
        val p = PoseProtocol(BodyPart.ARM_L, stdThreshold = 3f); t = 0; p.start(t)
        var flip = false
        repeat(150) {
            t += dt; flip = !flip
            // elbow jitters +-6 deg inside its range: in range but std ~6 > 2x3 -> hold never completes
            p.update(t, mapOf("shoulder" to 15f, "elbow" to if (flip) 6f else 18f, "wrist" to 10f))
        }
        assertEquals(0, capturing(p).stepIndex)
    }

    @Test fun outOfRangeBeforeHoldDoesNotStart() {
        val p = PoseProtocol(BodyPart.LEG_L); t = 0; p.start(t)
        feed(p, 3000, mapOf("knee" to 80f))
        assertEquals(0, capturing(p).stepIndex)
        assertEquals(0f, capturing(p).holdProgress)
    }

    @Test fun warningRetryOnlyFailedJointAndFiveOfFive() {
        val p = PoseProtocol(BodyPart.HAND_R); t = 0; p.start(t)
        repeat(3) { feed(p, 1700) }
        assertEquals(3, capturing(p).stepIndex) // pinch
        feed(p, 800) // hold ~53 %
        val w = feed(p, 100, mapOf("index" to 110f)) // index moves out of range during the hold
        w as ProtoState.Warning
        assertEquals("index", w.failedChannel)
        assertEquals("Check your index", w.title)
        assertEquals("moved during the hold", w.reason)
        assertEquals(listOf("middle", "pinky", "ring", "thumb"), w.keptChannels.sorted())

        p.retry()
        val c = capturing(p)
        assertEquals(3, c.stepIndex); assertEquals("index", c.retryChannel)
        // during the local retry other channels are ignored (even if missing / out of range)
        feed(p, 1700, mapOf("thumb" to null, "middle" to 200f))
        assertEquals(4, capturing(p).stepIndex) // reopen
        feed(p, 1700)
        val done = p.state as ProtoState.Done
        assertEquals(5, done.result.passedCount)
        assertEquals(5, done.result.total)
        val idx = done.result.channels.first { it.channelId == "index" }
        assertTrue(idx.retried); assertEquals(5, idx.captured.size)
        val thumb = done.result.channels.first { it.channelId == "thumb" }
        assertEquals(5, thumb.captured.size) // kept from the warned pose
        val types = done.result.events.map { it.type }
        assertEquals(EventType.START, types.first())
        assertTrue(EventType.WARNING in types && EventType.RETRY_PASSED in types)
        assertTrue(types.indexOf(EventType.WARNING) < types.indexOf(EventType.RETRY_PASSED))
    }

    @Test fun leftFrameWarning() {
        val p = PoseProtocol(BodyPart.ARM_R); t = 0; p.start(t)
        feed(p, 700)
        val w = feed(p, 500, mapOf("wrist" to null))
        w as ProtoState.Warning
        assertEquals("wrist", w.failedChannel)
        assertEquals("left the frame", w.reason)
        assertEquals(listOf("elbow", "shoulder"), w.keptChannels.sorted())
    }

    @Test fun wholePartOutOfViewResetsInsteadOfWarning() {
        val p = PoseProtocol(BodyPart.ARM_R); t = 0; p.start(t)
        feed(p, 700)
        feed(p, 600, inView = false)
        val c = capturing(p)
        assertEquals(0, c.stepIndex)
        assertTrue(!c.inView)
    }

    @Test fun skipMarksChannelFailed() {
        val p = PoseProtocol(BodyPart.LEG_R); t = 0; p.start(t)
        feed(p, 800)
        feed(p, 100, mapOf("knee" to 70f)) as ProtoState.Warning
        p.skipFailed()
        repeat(4) { feed(p, 1700) }
        val r = (p.state as ProtoState.Done).result
        assertEquals(2, r.passedCount); assertEquals(3, r.total)
        assertTrue(!r.channels.first { it.channelId == "knee" }.passed)
        assertTrue(r.events.any { it.type == EventType.SKIPPED })
    }
}
