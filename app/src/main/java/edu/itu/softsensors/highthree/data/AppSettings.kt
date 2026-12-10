package edu.itu.softsensors.highthree.data

import edu.itu.softsensors.highthree.vision.BodyPart
import edu.itu.softsensors.highthree.vision.HandCalibration
import edu.itu.softsensors.highthree.vision.Smoothing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

enum class PoseModel(val asset: String, val label: String) {
    LITE("pose_landmarker_lite.task", "Lite"),
    FULL("pose_landmarker_full.task", "Full"),
}

enum class DelegatePref { GPU, CPU }
enum class CameraFacing { FRONT, BACK }
enum class ThemePref { SYSTEM, LIGHT, DARK }
enum class Lang { EN, TR }

@Serializable
data class AppSettings(
    val poseModel: PoseModel = PoseModel.FULL,
    val delegate: DelegatePref = DelegatePref.GPU,
    val camera: CameraFacing = CameraFacing.FRONT,
    val mirrorPreview: Boolean = true,
    val smoothing: Smoothing = Smoothing.MEDIUM,
    val showAngleLabels: Boolean = true,
    val theme: ThemePref = ThemePref.SYSTEM,
    val language: Lang = Lang.EN,
    val selectedPart: BodyPart = BodyPart.AUTO,
    /** User's open-hand raw joint values: "HAND_L"/"HAND_R" -> joint id -> degrees (see vision.HandCalibration). */
    val handZero: Map<String, Map<String, Float>> = emptyMap(),
    /** User's fist raw joint values, same keys. */
    val handFist: Map<String, Map<String, Float>> = emptyMap(),
    /** Last calibration time per hand key (epoch ms), shown in Settings. */
    val handCalibratedAt: Map<String, Long> = emptyMap(),
    /** Field fallback (Track "L/R wrong? Swap"): flips the live left/right hand labels. Default off. */
    val swapHands: Boolean = false,
)

/** Settings persisted as JSON in filesDir/settings.json. Pass a plain directory so it is JVM-testable. */
class SettingsStore(dir: File) {
    private val file = File(dir, "settings.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    /** Hand calibration check of the loaded settings: hand key -> validation; logged by the app. */
    var loadReport: Map<String, HandCalibration.Validation> = emptyMap(); private set
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    private fun load(): AppSettings {
        val raw = try {
            if (file.exists()) json.decodeFromString(AppSettings.serializer(), file.readText()) else AppSettings()
        } catch (e: Exception) {
            AppSettings()
        }
        // already-stored bad user points (e.g. a fist barely above open) are dropped here, no manual Reset needed
        val (z, f, report) = HandCalibration.sanitize(raw.handZero, raw.handFist)
        loadReport = report
        val clean = raw.copy(handZero = z, handFist = f)
        if (clean != raw) runCatching { file.writeText(json.encodeToString(AppSettings.serializer(), clean)) }
        return clean
    }

    fun update(f: (AppSettings) -> AppSettings) {
        val n = f(_state.value)
        _state.value = n
        runCatching { file.writeText(json.encodeToString(AppSettings.serializer(), n)) }
    }
}
