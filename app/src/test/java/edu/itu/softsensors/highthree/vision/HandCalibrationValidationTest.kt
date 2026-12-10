package edu.itu.softsensors.highthree.vision

import edu.itu.softsensors.highthree.calib.GuidedSession
import edu.itu.softsensors.highthree.data.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** Median capture, validation of user points, per-joint clamp, sanitising stored settings. */
class HandCalibrationValidationTest {
    private val D = HandCalibration.DEFAULTS
    private fun span(id: String) = D.getValue(id).fist - D.getValue(id).open
    private fun defaultOpen() = D.mapValues { it.value.open }
    private fun defaultFist() = D.mapValues { it.value.fist }

    @Test fun fingersCoveredCountsFullyCalibratedFingers() {
        assertEquals(0, HandCalibration.fingersCovered(null))
        assertEquals(5, HandCalibration.fingersCovered(defaultOpen()))
        assertEquals(4, HandCalibration.fingersCovered(defaultOpen() - "index_dip"))
        assertEquals(1, HandCalibration.fingersCovered(mapOf("thumb_mcp" to 1f, "thumb_ip" to 2f, "index_mcp" to 3f)))
    }

    @Test fun medianIgnoresSingleOutlierFrame() {
        val frames = List(9) { i -> mapOf("ring_pip" to 20f + (i % 3), "thumb_ip" to 30f) } +
            listOf(mapOf("ring_pip" to 140f, "thumb_ip" to Float.NaN))
        val m = HandCalibration.captureMedian(frames)
        assertEquals(21f, m.getValue("ring_pip"), 1f)
        assertEquals(30f, m.getValue("thumb_ip"), 0f)
        assertTrue(HandCalibration.captureMedian(emptyList()).isEmpty())
    }

    @Test fun guidedOpenPoseUsesMedianOfHoldWindow() {
        var now = 0L
        val g = GuidedSession(BodyPart.HAND_L) { now }
        var captured: Map<String, Float>? = null
        g.onZero = { captured = it }
        g.start()
        val openCh = mapOf("thumb" to 5f, "index" to 5f, "middle" to 5f, "ring" to 5f, "pinky" to 5f)
        val raw = defaultOpen()
        var i = 0
        while (captured == null && now < 5000) {
            now += 33; i++
            // one glitched frame in the middle of the hold (thumb depth flip / ring mid-glitch)
            val r = if (i == 20) raw + mapOf("ring_pip" to 140f, "thumb_mcp" to 90f) else raw
            g.onSnapshot(AngleSnapshot(part = BodyPart.HAND_L, channels = openCh, inView = true, rawValues = r, timestampMs = now))
        }
        val z = assertNotNullAndGet(captured)
        assertEquals(D.getValue("ring_pip").open, z.getValue("ring_pip"), 1e-3f)
        assertEquals(D.getValue("thumb_mcp").open, z.getValue("thumb_mcp"), 1e-3f)
        assertEquals(z, g.zero)
    }

    private fun <T> assertNotNullAndGet(v: T?): T { assertNotNull(v); return v!! }

    @Test fun narrowFistSpanIsRejectedAndHalfBendStaysHalf() {
        val open = defaultOpen()
        val fist = defaultFist() + ("ring_pip" to D.getValue("ring_pip").open + 5f)   // span 5° on ring_pip
        val v = HandCalibration.validate(open, fist)
        assertEquals(listOf("ring_pip"), v.rejectedFist)
        assertEquals(13, v.fist.size)
        assertFalse("ring_pip" in v.fist)
        val cal = HandCalibration.effective(open, fist)
        assertEquals(span("ring_pip"), cal.getValue("ring_pip").fist - cal.getValue("ring_pip").open, 1e-3f)
        val half = D.getValue("ring_pip").open + 0.5f * span("ring_pip")
        val out = HandCalibration.apply(mapOf("ring_pip" to half), cal).getValue("ring_pip")
        assertEquals(0.5f * HandCalibration.anatomicalFist("ring_pip"), out, 1f)   // ~50, not 120

        // the old behaviour for comparison: the 5° span (widened to MIN_SPAN) saturated
        val old = HandCalibration.value(half, JointCal(D.getValue("ring_pip").open, D.getValue("ring_pip").open + 5f), 100f, 120f)
        assertEquals(120f, old, 0f)
    }

    @Test fun spanThresholdsAndOpenShift() {
        // >= 0.5 x default span and >= 20°
        assertEquals(0.5f * span("index_pip"), HandCalibration.minUserSpan("index_pip"), 1e-3f)
        assertEquals(20f, HandCalibration.minUserSpan("index_mcp"), 1e-3f)
        // joints whose default span is < 20° need at least the default span
        assertEquals(span("index_dip"), HandCalibration.minUserSpan("index_dip"), 1e-3f)
        // a fist below the open point is rejected
        assertEquals(listOf("index_pip"), HandCalibration.validate(null, mapOf("index_pip" to 0f)).rejectedFist)
        // an open value 40° away from the default open is ignored; the fist is then judged against the default open
        val v = HandCalibration.validate(mapOf("middle_pip" to D.getValue("middle_pip").open + 40f), mapOf("middle_pip" to 90f))
        assertEquals(listOf("middle_pip"), v.rejectedOpen)
        assertEquals(90f, v.fist.getValue("middle_pip"), 0f)
        // open-only (Track Zero) keeps the default span from the user's open point
        val cal = HandCalibration.effective(mapOf("index_pip" to 18.4f), null).getValue("index_pip")
        assertEquals(JointCal(18.4f, 18.4f + span("index_pip")), cal)
    }

    @Test fun clampPerJointAtAnatomicalPlus15() {
        val far = D.mapValues { it.value.fist + 500f }
        val out = HandCalibration.apply(far)
        assertEquals(100f, out.getValue("index_mcp"), 0f)
        assertEquals(115f, out.getValue("middle_pip"), 0f)
        assertEquals(85f, out.getValue("ring_dip"), 0f)
        assertEquals(65f, out.getValue("thumb_mcp"), 0f)
        assertEquals(90f, out.getValue("thumb_ip"), 0f)
        assertEquals(HandCalibration.CLAMP_MIN, HandCalibration.apply(mapOf("index_mcp" to -500f)).getValue("index_mcp"), 0f)
    }

    @Test fun storedBadSettingsAreSanitisedOnLoad() {
        val dir = Files.createTempDirectory("ht_settings").toFile()
        try {
            val fist = defaultFist().toMutableMap().apply { this["ring_pip"] = D.getValue("ring_pip").open + 5f }
            val open = defaultOpen().toMutableMap().apply { this["thumb_ip"] = 90f }   // 69° off the default open
            SettingsStore(dir).update { it.copy(handZero = mapOf("HAND_L" to open), handFist = mapOf("HAND_L" to fist)) }

            val s = SettingsStore(dir)   // reload from disk
            val st = s.state.value
            assertFalse("ring_pip" in st.handFist.getValue("HAND_L"))
            assertFalse("thumb_ip" in st.handZero.getValue("HAND_L"))
            assertEquals(13, st.handFist.getValue("HAND_L").size)
            val rep = s.loadReport.getValue("HAND_L")
            assertEquals(listOf("thumb_ip"), rep.rejectedOpen)
            assertTrue("ring_pip" in rep.rejectedFist)
            // persisted, so the next load is already clean
            assertFalse(SettingsStore(dir).loadReport.getValue("HAND_L").anyRejected)
        } finally {
            dir.deleteRecursively()
        }
    }
}
