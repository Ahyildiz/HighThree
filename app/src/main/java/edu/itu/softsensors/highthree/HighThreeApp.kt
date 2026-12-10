package edu.itu.softsensors.highthree

import android.app.Application
import android.os.SystemClock
import edu.itu.softsensors.highthree.calib.GuidedSession
import edu.itu.softsensors.highthree.calib.SeriesRecorder
import edu.itu.softsensors.highthree.camera.CameraSession
import edu.itu.softsensors.highthree.data.AngleSeries
import edu.itu.softsensors.highthree.data.SessionKind
import edu.itu.softsensors.highthree.data.Session
import edu.itu.softsensors.highthree.data.SessionStore
import edu.itu.softsensors.highthree.data.SettingsStore
import edu.itu.softsensors.highthree.vision.AngleSnapshot
import edu.itu.softsensors.highthree.vision.BodyPart
import edu.itu.softsensors.highthree.vision.LandmarkEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

/** Manual DI: one instance of each long-lived service. */
class HighThreeApp : Application() {
    lateinit var container: AppContainer; private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsStore(app.filesDir)
    val store = SessionStore(app.filesDir)
    val engine = LandmarkEngine(app)
    val camera = CameraSession(app, engine)
    val hub = TrackingHub(engine, settings, scope)
    val jointLog = LiveJointLogger(app, scope).also { hub.jointLog = it }
    val cameraGranted = MutableStateFlow(false)
    /** Wearable demo · Squat (recorded textile-sensor squat). */
    val squat = SquatDemo(app, store)
    /** Self-update from our server; checked once per launch in the background. */
    val updates = edu.itu.softsensors.highthree.update.UpdateInstaller(app, scope).also { it.checkOnStartup() }

    // ---- guided calibration (shared by the guided screens) ----
    var guided: GuidedSession? = null; private set
    private var guidedListener: ((AngleSnapshot) -> Unit)? = null
    /** Patient chosen last time; preselected in Prepare / Results. */
    val lastPatient = MutableStateFlow<String?>(null)
    /** Sessions › New session: part preselected in Prepare (consumed once), and the just-saved session to highlight. */
    var preselectPart: BodyPart? = null
    val highlightSession = MutableStateFlow<String?>(null)
    /** Sessions › New session › Free movement: the chosen part + movement name for the recording screen. */
    var freeTarget: edu.itu.softsensors.highthree.data.NewSessionTarget.Free? = null

    fun startGuided(part: BodyPart): GuidedSession {
        stopGuided()
        val g = GuidedSession(part) { SystemClock.elapsedRealtime() }
        g.patientId = lastPatient.value
        g.onZero = { z -> hub.setZero(part, z) }
        g.onFist = { f -> hub.setFist(part, f) }
        hub.override.value = part
        val l: (AngleSnapshot) -> Unit = { g.onSnapshot(it) }
        hub.addListener(l); guidedListener = l
        guided = g
        g.start()
        return g
    }

    /** Stops feeding the protocol (keeps the result for Results / picker). */
    fun stopGuided() {
        guidedListener?.let { hub.removeListener(it) }
        guidedListener = null
        hub.override.value = null
    }

    fun saveGuided(): Session? {
        val g = guided ?: return null
        val pid = g.patientId ?: return null
        val r = g.protocol.result()
        val s = SessionStore.fromProtocol(
            g.savedSessionId ?: store.newId(), pid, r, g.startedAt, g.recorder.export(), g.relNow(),
            zeroOffsets = g.zero ?: hub.openFor(g.part),
            fistValues = g.fist ?: hub.fistFor(g.part),
        )
        store.saveSession(s)
        g.savedSessionId = s.id
        lastPatient.value = pid
        stopGuided()
        return s
    }

    // ---- free recording ----
    val recording = MutableStateFlow(false)
    var recorder = SeriesRecorder(); private set
    var recordPart: BodyPart? = null; private set
    var recordStartedAt = 0L; private set
    private var recordStartMono = 0L
    var lastRecordingMs = 0L; private set
    var pendingRecording: AngleSeries? = null; private set
    private var recListener: ((AngleSnapshot) -> Unit)? = null

    /** Free movement: marks (ms since start) of the current/last recording. */
    val recordMarks = MutableStateFlow<List<Long>>(emptyList())

    fun markRecording() {
        if (recording.value) recordMarks.value = recordMarks.value + (SystemClock.elapsedRealtime() - recordStartMono)
    }

    fun startRecording(part: BodyPart, maxRows: Int = 3000) {
        stopRecording(keep = false)
        recordMarks.value = emptyList()
        recorder = SeriesRecorder(maxRows)
        recordPart = part
        hub.override.value = part
        recordStartedAt = System.currentTimeMillis()
        recordStartMono = SystemClock.elapsedRealtime()
        recorder.begin(recordStartMono)
        val l: (AngleSnapshot) -> Unit = { s -> if (s.part == part) recorder.add(SystemClock.elapsedRealtime(), s.values) }
        hub.addListener(l); recListener = l
        recording.value = true
    }

    fun stopRecording(keep: Boolean = true) {
        recListener?.let { hub.removeListener(it) }
        recListener = null
        if (recording.value) {
            lastRecordingMs = SystemClock.elapsedRealtime() - recordStartMono
            pendingRecording = if (keep) recorder.export() else null
            hub.override.value = null
        }
        recording.value = false
    }

    fun saveRecording(patientId: String): Session? {
        val series = pendingRecording ?: return null
        val part = recordPart ?: return null
        val s = Session(
            id = store.newId(), patientId = patientId, bodyPart = part, kind = SessionKind.RECORDING,
            startTime = recordStartedAt, durationMs = lastRecordingMs,
            events = listOf(
                edu.itu.softsensors.highthree.data.SessionEvent(0, "START", "Recording started (${part.label})"),
                edu.itu.softsensors.highthree.data.SessionEvent(lastRecordingMs, "SAVED", "Saved for $patientId"),
            ),
            series = series,
            zeroOffsets = hub.openFor(part),
            fistValues = hub.fistFor(part),
        )
        store.saveSession(s)
        pendingRecording = null
        lastPatient.value = patientId
        return s
    }

    /** Saves the stopped free-movement recording for [patientId] (ROM per joint, ≤ 10 Hz trace, marks). */
    fun saveFreeMovement(patientId: String, title: String): Session? {
        val series = pendingRecording ?: return null
        val part = recordPart ?: return null
        val s = edu.itu.softsensors.highthree.data.FreeMovement.build(
            id = store.newId(), patientId = patientId, part = part, name = title,
            startTime = recordStartedAt, durationMs = lastRecordingMs, series = series, marksMs = recordMarks.value,
            labels = part.joints.associate { it.id to it.label },
            zeroOffsets = hub.openFor(part), fistValues = hub.fistFor(part),
        )
        store.saveSession(s)
        pendingRecording = null
        lastPatient.value = patientId
        return s
    }

    fun discardRecording() { stopRecording(keep = false); pendingRecording = null; recordMarks.value = emptyList() }
}
