package edu.itu.softsensors.highthree

import android.util.Log
import edu.itu.softsensors.highthree.data.SettingsStore
import edu.itu.softsensors.highthree.sensor.NoSensor
import edu.itu.softsensors.highthree.sensor.SensorSource
import edu.itu.softsensors.highthree.vision.AngleProcessor
import edu.itu.softsensors.highthree.vision.AngleSnapshot
import edu.itu.softsensors.highthree.vision.BodyPart
import edu.itu.softsensors.highthree.vision.LandmarkEngine
import edu.itu.softsensors.highthree.vision.ModelPlan
import edu.itu.softsensors.highthree.vision.PartVisibility
import edu.itu.softsensors.highthree.vision.HandCalibration
import edu.itu.softsensors.highthree.vision.JointCal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Turns engine frames into smoothed angles for the selected part. [override] lets a guided flow / recording pin
 * a concrete part regardless of the Track selection.
 */
class TrackingHub(private val engine: LandmarkEngine, private val settings: SettingsStore, scope: CoroutineScope) {
    private val processor = AngleProcessor(settings.state.value.smoothing)
    private val _angles = MutableStateFlow(AngleSnapshot())
    val angles: StateFlow<AngleSnapshot> = _angles.asStateFlow()
    val override = MutableStateFlow<BodyPart?>(null)
    var sensor: SensorSource = NoSensor
    /** Lab joint log, set by the container. */
    @Volatile var jointLog: LiveJointLogger? = null

    /** Listeners called on every processed snapshot (recorder, guided protocol). */
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(AngleSnapshot) -> Unit>()
    fun addListener(l: (AngleSnapshot) -> Unit) = listeners.add(l)
    fun removeListener(l: (AngleSnapshot) -> Unit) = listeners.remove(l)

    /** Pose stride used in AUTO (hand every frame, pose every n-th). 1 = both every frame. */
    val autoPoseStride = MutableStateFlow(AUTO_POSE_STRIDE)

    init {
        // run only the model(s) the current selection needs
        scope.launch {
            combine(settings.state.map { it.selectedPart }, override, autoPoseStride) { sel, ov, stride ->
                ModelPlan.forSelection(ov ?: sel, stride)
            }.distinctUntilChanged().collect { engine.setPlan(it) }
        }
        scope.launch {
            engine.frames.collect { f ->
                processor.smoothing = settings.state.value.smoothing
                val selected = override.value ?: settings.state.value.selectedPart
                val part = PartVisibility.effective(selected, f)
                val snap = processor.process(part, f, calibFor(part))
                _angles.value = snap
                jointLog?.offer(part, f, snap)
                listeners.forEach { runCatching { it(snap) } }
            }
        }
    }

    fun resetRom() = processor.resetRom()

    /** The user's captured open-hand raw values for [part] (empty if none / not a hand). */
    fun openFor(part: BodyPart?): Map<String, Float> =
        part?.let { HandCalibration.key(it) }?.let { settings.state.value.handZero[it] } ?: emptyMap()

    /** The user's captured fist raw values for [part] (empty if none / not a hand). */
    fun fistFor(part: BodyPart?): Map<String, Float> =
        part?.let { HandCalibration.key(it) }?.let { settings.state.value.handFist[it] } ?: emptyMap()

    /** Effective two-point calibration for a hand part (defaults + user's values), null for limbs. */
    fun calibFor(part: BodyPart?): Map<String, JointCal>? {
        val key = part?.let { HandCalibration.key(it) } ?: return null
        val st = settings.state.value
        return HandCalibration.effective(st.handZero[key], st.handFist[key])
    }

    /** Stores [raw] (uncalibrated joint values of an open, straight hand) as [part]'s open point. */
    fun setZero(part: BodyPart, raw: Map<String, Float>) {
        val key = HandCalibration.key(part) ?: return
        val v = HandCalibration.capture(raw)
        if (v.isEmpty()) return
        store(key, v, settings.state.value.handFist[key], "open")
    }

    /** Stores [raw] (uncalibrated joint values of a full fist) as [part]'s fist point. */
    fun setFist(part: BodyPart, raw: Map<String, Float>) {
        val key = HandCalibration.key(part) ?: return
        val v = HandCalibration.capture(raw)
        if (v.isEmpty()) return
        store(key, settings.state.value.handZero[key], v, "fist")
    }

    /** Validates and stores one hand's points; only accepted joints are kept, rejections are logged. */
    private fun store(key: String, open: Map<String, Float>?, fist: Map<String, Float>?, what: String) {
        val v = HandCalibration.validate(open, fist)
        lastValidation[key] = v
        Log.i("HT", "hand_calib set $what $key: ${v.describe()}")
        settings.update { st ->
            st.copy(
                handZero = if (v.open.isEmpty()) st.handZero - key else st.handZero + (key to v.open),
                handFist = if (v.fist.isEmpty()) st.handFist - key else st.handFist + (key to v.fist),
                handCalibratedAt = if (v.open.isEmpty() && v.fist.isEmpty()) st.handCalibratedAt - key
                    else st.handCalibratedAt + (key to System.currentTimeMillis()),
            )
        }
        processor.resetRom()
    }

    /** Latest validation per hand key (set on load and on every capture) for the autotest report. */
    val lastValidation = java.util.concurrent.ConcurrentHashMap<String, HandCalibration.Validation>(settings.loadReport)

    init {
        for ((k, v) in settings.loadReport) Log.i("HT", "hand_calib load $k: ${v.describe()}")
    }

    /** Zero (open point only) from the current snapshot (Track screen button). False if no hand is measured. */
    fun zeroNow(): Boolean {
        val s = _angles.value
        val p = s.part ?: return false
        if (!p.isHand || s.rawValues.isEmpty()) return false
        setZero(p, s.rawValues)
        return true
    }

    /** Back to the default calibration for one hand (Settings). */
    fun resetCalibration(part: BodyPart) {
        val key = HandCalibration.key(part) ?: return
        settings.update { it.copy(handZero = it.handZero - key, handFist = it.handFist - key, handCalibratedAt = it.handCalibratedAt - key) }
        processor.resetRom()
    }

    /** Back to the default calibration for both hands (Settings global Reset). */
    fun resetAllCalibration() {
        settings.update { it.copy(handZero = emptyMap(), handFist = emptyMap(), handCalibratedAt = emptyMap()) }
        processor.resetRom()
    }

    companion object {
        const val AUTO_POSE_STRIDE = 1
    }
}
