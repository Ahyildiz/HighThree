package edu.itu.softsensors.highthree.calib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SensorCalibrationTest {
    private val data: SquatData by lazy {
        // the shipped asset (web_src/build_squat.py); unit tests run in the app module dir
        SquatData.parse(File("src/main/assets/squat/squat.json").readText())
    }

    @Test fun twoPointMapIsLinearThroughBothPoints() {
        val c = SensorCal(standPf = 200f, standDeg = 20f, squatPf = 500f, squatDeg = 130f, clampMin = -10f, clampMax = 155f)
        assertEquals(20f, c.degrees(200f), 1e-4f)
        assertEquals(130f, c.degrees(500f), 1e-4f)
        assertEquals(75f, c.degrees(350f), 1e-4f)
    }

    @Test fun mapIsClampedLikeTheHandCalibration() {
        val c = SensorCal(200f, 20f, 500f, 130f, -10f, 155f)
        assertEquals(-10f, c.degrees(0f), 1e-4f)      // 20 + (-200/300) * 110 = -53 -> -10
        assertEquals(155f, c.degrees(1000f), 1e-4f)   // far past the squat -> anatomical deep squat + 15
        // degenerate span: stays at the stand angle instead of dividing by zero
        assertEquals(20f, SensorCal(200f, 20f, 200f, 130f, -10f, 155f).degrees(400f), 1e-4f)
    }

    @Test fun implausibleSpanIsFlagged() {
        assertFalse(SensorCalibration.spanCheck("knee", 200f, 300f, 285f, 0.5f).plausible)     // 35 % of expected
        assertTrue(SensorCalibration.spanCheck("knee", 200f, 400f, 285f, 0.5f).plausible)      // 70 %
        assertFalse(SensorCalibration.spanCheck("hip", 300f, 70f, 258f, 0.5f).plausible)       // wrong sign
        assertEquals(0.35f, SensorCalibration.spanCheck("knee", 200f, 300f, 285.7f, 0.5f).fraction, 0.01f)
    }

    @Test fun medianIgnoresOutliers() {
        assertEquals(3f, SensorCalibration.median(listOf(1f, 3f, 100f, 3f, 2f)), 1e-6f)
        assertEquals(2.5f, SensorCalibration.median(listOf(1f, 2f, 3f, 4f)), 1e-6f)
    }

    @Test fun squatJsonLoads() {
        assertEquals(912, data.n)
        assertEquals(data.n, data.kneePf.size); assertEquals(data.n, data.hipMp.size)
        assertEquals(124.8f, data.meta.alignment.offsetS, 1e-3f)
        assertEquals(0.920f, data.meta.alignment.rKnee, 0.002f)
        assertEquals(0.912f, data.meta.alignment.rHip, 0.002f)
        assertEquals("Participant S-01", data.meta.participant)
        assertEquals(setOf("Shoulder", "Hip", "Knee", "Ankle", "Toe"), data.pts.keys)
        assertTrue(data.pts.values.all { p -> p.x.all { it == null || it in 0f..1f } && p.y.all { it == null || it in 0f..1f } })
    }

    /** Real slice of the recording (first ~13 s): both captures automatic, medians over the 1.5 s hold. */
    @Test fun holdCaptureOnRealSliceGivesExpectedDegrees() {
        val (c, st) = SquatCalibrator.runOn(data, 0, 400)
        val done = st as? SquatState.Done ?: error("expected Done, got $st")
        val stand = c.stand!!; val squat = c.squat!!
        // reference run of web_src/build_squat.py: stand at 6.475 s, squat at 8.991 s
        assertEquals(6475.0, stand.tMs.toDouble(), 70.0)
        assertEquals(8991.0, squat.tMs.toDouble(), 70.0)
        assertTrue("hold window >= 1.5 s of 30 Hz samples", stand.samples >= 45 && squat.samples >= 45)
        assertEquals(202.7f, stand.pf.getValue("knee"), 1.5f); assertEquals(21.5f, stand.deg.getValue("knee"), 0.5f)
        assertEquals(65.7f, stand.pf.getValue("hip"), 1.5f); assertEquals(12.0f, stand.deg.getValue("hip"), 0.5f)
        assertEquals(489.0f, squat.pf.getValue("knee"), 1.5f); assertEquals(127.6f, squat.deg.getValue("knee"), 1.0f)
        assertEquals(328.2f, squat.pf.getValue("hip"), 2.0f); assertEquals(126.3f, squat.deg.getValue("hip"), 1.0f)
        // calibrated sensor at the deepest frame and at a standing frame ~ the marker angle
        val deep = (0 until data.n).maxBy { data.kneeRef[it] ?: 0f }
        assertEquals(data.kneeRef[deep]!!, done.cal.getValue("knee").degrees(data.kneePf[deep]!!), 8f)
        val standI = 160   // 5.4 s, standing
        assertEquals(data.kneeRef[standI]!!, done.cal.getValue("knee").degrees(data.kneePf[standI]!!), 8f)
        assertTrue(done.checks.all { it.plausible })
        assertEquals(listOf("START", "CAPTURED", "CAPTURED", "DONE"), c.eventLog.map { it.type })
    }

    @Test fun calibratedSensorMatchesMarkersOverTheClip() {
        val (_, st) = SquatCalibrator.runOn(data)
        val done = st as SquatState.Done
        val knee = SensorCalibration.fit(SensorCalibration.series(data, "knee", done.cal.getValue("knee")), data.kneeRef)
        val hip = SensorCalibration.fit(SensorCalibration.series(data, "hip", done.cal.getValue("hip")), data.hipRef)
        assertEquals(0.920f, knee.r, 0.005f); assertEquals(0.912f, hip.r, 0.005f)
        assertEquals(11.1f, knee.mae, 0.5f); assertEquals(13.5f, hip.mae, 0.5f)
        val mpKnee = SensorCalibration.fit(data.kneeMp, data.kneeRef)
        assertTrue("MediaPipe knee r ${mpKnee.r}", mpKnee.r > 0.99f)
    }

    @Test fun implausibleCaptureWarnsAndRetryKeepsStand() {
        val c = SquatCalibrator(data.meta.calibration); c.start()
        // a bad stand reading: knee already near the squat level -> squat - stand span far below 50 % of expected
        val bad = SensorCapture(SquatPose.STAND, 0, mapOf("knee" to 420f, "hip" to 66f), mapOf("knee" to 21f, "hip" to 12f), 45)
        c.forceStand(bad)
        var st: SquatState = c.state
        for (i in 0 until 400) { st = c.update(data.tMs(i), data.pfAt(i), data.refAt(i)); if (st !is SquatState.Capturing) break }
        val w = st as? SquatState.Warning ?: error("expected Warning, got $st")
        assertEquals(listOf("knee"), w.bad.map { it.joint })
        assertTrue(w.bad.first().fraction < 0.5f)
        c.retrySquat()
        val cap = c.state as SquatState.Capturing
        assertEquals(SquatPose.SQUAT, cap.pose); assertTrue(cap.retry)
        assertNotNull(c.stand)
        assertTrue(c.eventLog.any { it.type == "WARNING" && it.text.contains("knee") })
    }

    @Test fun movingSignalNeverCaptures() {
        val c = SquatCalibrator(data.meta.calibration); c.start()
        val ref = mapOf("knee" to 20f, "hip" to 10f)          // inside the stand gate
        var st: SquatState = c.state
        for (k in 0 until 120) {                             // 4 s, knee pF swinging by 100 pF
            st = c.update(k * 33L, mapOf("knee" to 200f + if (k % 20 < 10) 0f else 100f, "hip" to 66f), ref)
        }
        val cap = st as SquatState.Capturing
        assertEquals(SquatPose.STAND, cap.pose)
        assertTrue(cap.holdProgress < 1f)
        assertTrue("knee steadiness ${cap.steadiness}", cap.steadiness.getValue("knee") < 0.1f)
        assertEquals(1f, cap.steadiness.getValue("hip"), 1e-6f)
    }

    @Test fun loopingBackDropsTheHold() {
        val c = SquatCalibrator(data.meta.calibration); c.start()
        val ref = mapOf("knee" to 20f, "hip" to 10f); val pf = mapOf("knee" to 200f, "hip" to 66f)
        for (k in 0..30) c.update(5000L + k * 33L, pf, ref)   // ~1 s held
        val before = (c.state as SquatState.Capturing).holdProgress
        c.update(100L, pf, ref)                               // video looped to the start
        assertTrue(before > 0.6f)
        assertEquals(0f, (c.state as SquatState.Capturing).holdProgress, 1e-6f)
    }
}
