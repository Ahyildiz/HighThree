package edu.itu.softsensors.highthree

import android.content.Context
import android.os.SystemClock
import edu.itu.softsensors.highthree.calib.FitStats
import edu.itu.softsensors.highthree.calib.SQUAT_JOINTS
import edu.itu.softsensors.highthree.calib.SensorCal
import edu.itu.softsensors.highthree.calib.SensorCalibration
import edu.itu.softsensors.highthree.calib.SquatCalibrator
import edu.itu.softsensors.highthree.calib.SquatData
import edu.itu.softsensors.highthree.calib.SquatState
import edu.itu.softsensors.highthree.data.AngleSeries
import edu.itu.softsensors.highthree.data.JointCapture
import edu.itu.softsensors.highthree.data.Session
import edu.itu.softsensors.highthree.data.SessionEvent
import edu.itu.softsensors.highthree.data.SessionKind
import edu.itu.softsensors.highthree.data.SessionStore
import edu.itu.softsensors.highthree.vision.BodyPart
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * "Wearable demo · Squat": the recorded textile-sensor squat (assets/squat/squat.json + squat.mp4) replayed
 * through the two-pose sensor calibration. Shared by the squat screens and the autotest.
 */
class SquatDemo(private val context: Context, private val store: SessionStore) {
    /** The participant's right leg faces the camera (MediaPipe visibility R 0.98 vs L 0.75). */
    val part = BodyPart.LEG_R

    val data: SquatData by lazy { SquatData.parse(context.assets.open("squat/squat.json").bufferedReader().use { it.readText() }) }

    var calibrator: SquatCalibrator? = null; private set
    val state = MutableStateFlow<SquatState?>(null)
    private var startWall = 0L
    var startedAt = 0L; private set
    var savedSessionId: String? = null

    fun elapsed() = if (startWall == 0L) 0L else SystemClock.elapsedRealtime() - startWall

    fun start() {
        val c = SquatCalibrator(data.meta.calibration)
        startWall = SystemClock.elapsedRealtime(); startedAt = System.currentTimeMillis()
        c.start(0L)
        calibrator = c; savedSessionId = null
        state.value = c.state
    }

    /** Feeds sample [i] (in order; the UI catches up every frame it skipped). */
    fun feed(i: Int): SquatState? {
        val c = calibrator ?: return null
        val s = c.update(data.tMs(i), data.pfAt(i), data.refAt(i), elapsed())
        state.value = s
        return s
    }

    fun retry() { calibrator?.retrySquat(elapsed()); state.value = calibrator?.state }

    val cal: Map<String, SensorCal>? get() = (state.value as? SquatState.Done)?.cal

    /** Sensor-calibrated vs markers, MediaPipe vs markers, per joint, over the whole clip. */
    data class Fits(val sensor: Map<String, FitStats>, val camera: Map<String, FitStats>)

    fun fits(cal: Map<String, SensorCal>): Fits = Fits(
        SQUAT_JOINTS.associateWith { j -> SensorCalibration.fit(SensorCalibration.series(data, j, cal.getValue(j)), if (j == "knee") data.kneeRef else data.hipRef) },
        SQUAT_JOINTS.associateWith { j -> SensorCalibration.fit(if (j == "knee") data.kneeMp else data.hipMp, if (j == "knee") data.kneeRef else data.hipRef) },
    )

    /** Saves the finished calibration + whole-clip comparison for [patientId]. */
    fun save(patientId: String): Session? {
        val done = state.value as? SquatState.Done ?: return null
        val c = calibrator ?: return null
        val f = fits(done.cal)
        val step = 3   // ~10 Hz chart series
        val idx = (0 until data.n step step).toList()
        val series = AngleSeries(
            tMs = idx.map { data.tMs(it) },
            values = linkedMapOf(
                "knee_sensor" to idx.map { i -> data.kneePf[i]?.let { done.cal.getValue("knee").degrees(it) } },
                "knee_ref" to idx.map { data.kneeRef[it] },
                "hip_sensor" to idx.map { i -> data.hipPf[i]?.let { done.cal.getValue("hip").degrees(it) } },
                "hip_ref" to idx.map { data.hipRef[it] },
            ),
        )
        val captures = SQUAT_JOINTS.map { j ->
            val check = done.checks.first { it.joint == j }
            val sens = series.values.getValue("${j}_sensor").filterNotNull()
            JointCapture(
                id = j, label = "$j sensor", passed = check.plausible,
                values = mapOf("stand" to done.stand.deg.getValue(j), "squat" to done.squat.deg.getValue(j)),
                romMin = sens.minOrNull(), romMax = sens.maxOrNull(), retried = c.eventLog.any { it.type == "RETRY" },
            )
        }
        val events = c.eventLog.map { SessionEvent(it.tMs, it.type, it.text) } +
            SessionEvent(elapsed(), "INFO", "Whole clip: knee r %.2f / MAE %.0f°, hip r %.2f / MAE %.0f° (sensor vs markers)".format(
                f.sensor.getValue("knee").r, f.sensor.getValue("knee").mae, f.sensor.getValue("hip").r, f.sensor.getValue("hip").mae)) +
            SessionEvent(elapsed(), "SAVED", "Saved for $patientId")
        val s = Session(
            id = savedSessionId ?: store.newId(), patientId = patientId, bodyPart = part, kind = SessionKind.SQUAT_SENSOR,
            startTime = startedAt, durationMs = elapsed(), captures = captures, events = events, series = series,
            sensorCalibration = SQUAT_JOINTS.flatMap { j ->
                listOf("${j}_stand_pf" to done.stand.pf.getValue(j), "${j}_stand_deg" to done.stand.deg.getValue(j),
                    "${j}_squat_pf" to done.squat.pf.getValue(j), "${j}_squat_deg" to done.squat.deg.getValue(j))
            }.toMap(),
        )
        store.saveSession(s)
        savedSessionId = s.id
        return s
    }
}
