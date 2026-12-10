package edu.itu.softsensors.highthree.vision

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Replays docs/data/live_joints_check2.csv (left hand, OnePlus front camera, 10 rows/s) as a time sequence:
 * fixtures/hand_left_check2.json, made with
 * `python -I tools/hand_calib_from_csv.py docs/data/live_joints_check2.csv --flat 0-0 --fist 0-0 --sequence 31-48,62-66
 *  --fixture app/src/test/resources/fixtures/hand_left_check2.json`.
 */
class ThumbDepthFixtureTest {
    @Serializable data class Frame(
        val t: Float, val tMs: Long, val side: String, val score: Float, val imageMirrored: Boolean,
        val wrist: List<Float>, val world: List<List<Float>>,
    )
    @Serializable data class Fixture(val source: String, val frames: List<Frame>)

    private val fixture: Fixture by lazy {
        val text = javaClass.classLoader!!.getResource("fixtures/hand_left_check2.json")!!.readText()
        Json { ignoreUnknownKeys = true }.decodeFromString(Fixture.serializer(), text)
    }

    private fun toFrame(f: Frame, side: Side = Side.valueOf(f.side)): TrackingFrame {
        val world = f.world.map { Lm(it[0], it[1], it[2]) }
        val img = List(21) { Lm(f.wrist[0], f.wrist[1], 0f) }
        return TrackingFrame(timestampMs = f.tMs, hands = listOf(HandResult(side, f.score, img, world, f.imageMirrored)))
    }

    private fun maxStep(v: List<Float>) = v.zipWithNext().maxOf { (a, b) -> abs(b - a) }

    @Test fun steadyFistThumbStaysInOneBand() {
        val p = AngleProcessor(Smoothing.MEDIUM)
        val gated = ArrayList<Float>(); val ungated = ArrayList<Float>()
        for (f in fixture.frames.filter { it.side == "LEFT" && it.t <= 47.5f }) {
            val fr = toFrame(f)
            val s = p.process(BodyPart.HAND_L, fr)
            if (f.t in 40.5f..46.8f) {
                gated += s.channels.getValue("thumb")
                val raw = HandCalibration.apply(JointAngles.compute(BodyPart.HAND_L, fr))
                ungated += JointAngles.channels(BodyPart.HAND_L, raw).getValue("thumb")
            }
        }
        assertTrue("window has ${gated.size} frames", gated.size > 50)
        // the recording really contains the flips (74 -> 3 -> 52 -> 5) ...
        assertTrue("ungated max step ${maxStep(ungated)}", maxStep(ungated) > 40f)
        // ... and the displayed thumb no longer jumps
        assertTrue("displayed thumb max step ${maxStep(gated)} in $gated", maxStep(gated) <= 25f)
        // and it stays in the fist band, not in the flipped ~5° state
        assertTrue("min displayed thumb ${gated.min()}", gated.drop(3).min() > 35f)
    }

    @Test fun fingersGetNoExtraLag() {
        // finger channels are identical with and without the thumb gate
        val gatedProc = AngleProcessor(Smoothing.MEDIUM)
        for (f in fixture.frames.filter { it.side == "LEFT" && it.t <= 47.5f }) {
            val s = gatedProc.process(BodyPart.HAND_L, toFrame(f))
            val direct = ThumbDepthGate().filter(JointAngles.compute(BodyPart.HAND_L, toFrame(f)), 0L)
            for (k in listOf("index_mcp", "middle_pip", "ring_dip", "pinky_mcp")) {
                assertEquals(k, direct.getValue(k), JointAngles.compute(BodyPart.HAND_L, toFrame(f)).getValue(k), 0f)
            }
            assertTrue(s.channels.containsKey("index"))
        }
    }

    @Test fun reEntryMislabelIsSuppressed() {
        // replay labels + wrist positions through the smoother; gaps in the log (> 150 ms) become empty frames
        val sm = HandednessSmoother()
        var prevMs = -1L
        val out = ArrayList<Pair<Float, Side>>()
        for (f in fixture.frames) {
            if (prevMs >= 0 && f.tMs - prevMs > 150) repeat(((f.tMs - prevMs) / 33).toInt().coerceAtMost(200)) { sm.update(emptyList()) }
            prevMs = f.tMs
            out += f.t to sm.update(toFrame(f).hands).single().side
        }
        assertTrue("fixture has the 64.3 s RIGHT frames", fixture.frames.count { it.side == "RIGHT" } >= 2)
        val wrong = out.filter { it.second != Side.LEFT }
        assertTrue("non-LEFT outputs: $wrong", wrong.isEmpty())
    }
}
