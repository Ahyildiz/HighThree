package edu.itu.softsensors.highthree.vision

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Replays real phone frames: fixtures/hand_left_flat_fist.json = hand world landmarks exactly as MediaPipe
 * delivered them on the OnePlus (left hand, front camera, no images), cut into "flat" and "fist" segments.
 * Built from docs/data/live_joints_flat_fist.csv with tools/hand_calib_from_csv.py.
 */
class RecordedHandFixtureTest {
    @Serializable data class Frame(val t: Float, val seg: String, val side: String, val score: Float, val imageMirrored: Boolean, val world: List<List<Float>>)
    @Serializable data class Fixture(val source: String, val frames: List<Frame>)

    private val fixture: Fixture by lazy {
        val text = javaClass.classLoader!!.getResource("fixtures/hand_left_flat_fist.json")!!.readText()
        Json { ignoreUnknownKeys = true }.decodeFromString(Fixture.serializer(), text)
    }

    /** Same ingestion as LandmarkEngine.convertHands: world landmarks used as MediaPipe delivers them. */
    private fun toFrame(f: Frame): TrackingFrame {
        val world = f.world.map { Lm(it[0], it[1], it[2]) }
        val side = Side.valueOf(f.side)
        return TrackingFrame(hands = listOf(HandResult(side, f.score, world, world, f.imageMirrored)))
    }

    private fun part(f: Frame) = if (f.side == "LEFT") BodyPart.HAND_L else BodyPart.HAND_R

    private fun means(seg: String, calibrated: Boolean): Map<String, Float> {
        val frames = fixture.frames.filter { it.seg == seg }
        assertTrue("no $seg frames", frames.isNotEmpty())
        val sums = LinkedHashMap<String, Float>()
        for (f in frames) {
            val p = part(f)
            val raw = JointAngles.compute(p, toFrame(f))
            val v = if (calibrated) HandCalibration.apply(raw) else raw
            val ch = JointAngles.channels(p, v)
            (v + ch.mapKeys { "ch_${it.key}" }).forEach { (k, x) -> sums[k] = (sums[k] ?: 0f) + x }
        }
        return sums.mapValues { it.value / frames.size }
    }

    @Test fun fixtureLoaded() {
        assertTrue(fixture.frames.count { it.seg == "flat" } > 100)
        assertTrue(fixture.frames.count { it.seg == "fist" } > 30)
        assertTrue(fixture.frames.all { it.world.size == 21 })
    }

    @Test fun fistMcpsArePositive() {
        val fist = means("fist", calibrated = false)
        for (f in listOf("index", "middle", "ring", "pinky")) {
            assertTrue("${f}_mcp raw fist = ${fist["${f}_mcp"]}", fist.getValue("${f}_mcp") > 30f)
        }
    }

    @Test fun palmNormalFacesTheCameraOnFlatFrames() {
        // the flat segment was recorded palm toward the front camera: normal . (toward camera = -z) must be > 0
        val flat = fixture.frames.filter { it.seg == "flat" }
        val facing = flat.count { f ->
            val h = toFrame(f).hands.single()
            val n = JointAngles.palmFrame(h.world, h.rightHandedGeometry)!!.first
            -n[2] > 0f
        }
        assertTrue("palm faces camera in $facing / ${flat.size} flat frames", facing > flat.size * 0.9)
    }

    @Test fun acceptanceFlatWithin5AndFistAtLeast70() {
        val flat = means("flat", calibrated = true)
        val fist = means("fist", calibrated = true)
        for (ch in listOf("thumb", "index", "middle", "ring", "pinky")) {
            assertTrue("flat $ch = ${flat["ch_$ch"]}", abs(flat.getValue("ch_$ch")) <= 5f)
        }
        for (ch in listOf("index", "middle", "ring", "pinky")) {
            assertTrue("fist $ch = ${fist["ch_$ch"]}", fist.getValue("ch_$ch") >= 70f)
        }
        // thumb: anatomical fist targets MCP 50 / IP 75 -> channel ~62 (not a "finger" for the >= 70 rule)
        assertEquals(62.5f, fist.getValue("ch_thumb"), 8f)
    }

    @Test fun calibratedFlatFramesStayNearZeroFrameByFrame() {
        // per-frame view (not just the mean): the median flat channel should be within 5°
        val flat = fixture.frames.filter { it.seg == "flat" }
        for (ch in listOf("thumb", "index", "middle", "ring", "pinky")) {
            val v = flat.map { f -> JointAngles.channels(part(f), HandCalibration.apply(JointAngles.compute(part(f), toFrame(f))))[ch]!! }.sorted()
            assertTrue("median flat $ch = ${v[v.size / 2]}", abs(v[v.size / 2]) <= 5f)
        }
    }
}
