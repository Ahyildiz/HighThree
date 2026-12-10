package edu.itu.softsensors.highthree.data

import edu.itu.softsensors.highthree.calib.ProtocolResult
import edu.itu.softsensors.highthree.vision.BodyPart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class Patient(
    val id: String,              // "P-07"
    val initials: String? = null,
    val createdAt: Long = 0L,
    val note: String? = null,
)

@Serializable
data class SessionEvent(val tMs: Long, val type: String, val text: String, val channelId: String? = null)

@Serializable
data class JointCapture(
    val id: String,
    val label: String,
    val passed: Boolean,
    val values: Map<String, Float> = emptyMap(), // stepId -> captured angle
    val romMin: Float? = null,
    val romMax: Float? = null,
    val retried: Boolean = false,
)

/** Column-oriented angle series: [tMs][i] with [values][jointId][i] (null = not measured in that frame). */
@Serializable
data class AngleSeries(
    val tMs: List<Long> = emptyList(),
    val values: Map<String, List<Float?>> = emptyMap(),
)

/** SQUAT_SENSOR = "Wearable demo · Squat": textile knee/hip sensors calibrated against the camera. */
enum class SessionKind { CALIBRATION, RECORDING, SQUAT_SENSOR, FREE_MOVEMENT }

@Serializable
data class Session(
    val id: String,
    val patientId: String,
    val bodyPart: BodyPart,
    val kind: SessionKind,
    val startTime: Long,
    val durationMs: Long,
    val captures: List<JointCapture> = emptyList(),
    val events: List<SessionEvent> = emptyList(),
    val series: AngleSeries? = null,
    /** User's open-hand raw joint values (joint id -> degrees) in effect for this session (hands; vision.HandCalibration). */
    val zeroOffsets: Map<String, Float> = emptyMap(),
    /** User's fist raw joint values in effect for this session (hands); empty = defaults. */
    val fistValues: Map<String, Float> = emptyMap(),
    /** Squat sessions: the two capture points per sensor (knee_stand_pf, knee_stand_deg, knee_squat_pf, ...). */
    val sensorCalibration: Map<String, Float> = emptyMap(),
    /** Free movement: the movement name ("Free movement" when none was typed); null for other kinds. */
    val title: String? = null,
) {
    val passed get() = captures.count { it.passed }
    val total get() = captures.size
    /** ROM per joint: from captures, else from the series. */
    fun rom(): Map<String, Pair<Float, Float>> {
        val out = LinkedHashMap<String, Pair<Float, Float>>()
        for (c in captures) if (c.romMin != null && c.romMax != null) out[c.id] = c.romMin to c.romMax
        if (out.isEmpty()) series?.values?.forEach { (id, v) ->
            val nn = v.filterNotNull()
            if (nn.isNotEmpty()) out[id] = nn.min() to nn.max()
        }
        return out
    }
}

@Serializable
data class StoreData(val patients: List<Patient> = emptyList(), val sessions: List<Session> = emptyList())

/** Patients + sessions as one JSON file in [dir] (filesDir on the phone, a temp dir in tests). */
class SessionStore(dir: File, private val now: () -> Long = System::currentTimeMillis) {
    private val file = File(dir, "highthree_store.json")
    private val _data = MutableStateFlow(load())
    val data: StateFlow<StoreData> = _data.asStateFlow()
    val patients get() = _data.value.patients
    val sessions get() = _data.value.sessions

    private fun load(): StoreData {
        val d = try {
            if (file.exists()) JSON.decodeFromString(StoreData.serializer(), file.readText()) else null
        } catch (e: Exception) {
            file.copyTo(File(file.parentFile, file.name + ".corrupt"), overwrite = true)
            null
        }
        return d ?: StoreData(patients = SEED.map { Patient(it, createdAt = now()) }).also { write(it) }
    }

    private fun write(d: StoreData) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(JSON.encodeToString(StoreData.serializer(), d))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    @Synchronized private fun mutate(f: (StoreData) -> StoreData) {
        val n = f(_data.value)
        write(n)
        _data.value = n
    }

    /** Adds a patient from a two-digit number; returns an error message or null on success. */
    fun addPatient(number: String, initials: String?): String? {
        val err = validatePatientNumber(number, patients.map { it.id })
        if (err != null) return err
        val ini = initials?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        if (ini != null && !Regex("[A-ZÇĞİÖŞÜ]{1,3}").matches(ini)) return "Initials: 1–3 letters"
        mutate { it.copy(patients = it.patients + Patient(patientId(number), ini, now())) }
        return null
    }

    fun saveSession(s: Session) = mutate { d -> d.copy(sessions = d.sessions.filter { it.id != s.id } + s) }
    fun deleteSession(id: String) = mutate { d -> d.copy(sessions = d.sessions.filter { it.id != id }) }
    fun session(id: String) = sessions.firstOrNull { it.id == id }
    fun sessionsFor(patientId: String) = sessions.filter { it.patientId == patientId }.sortedBy { it.startTime }
    fun newId(): String = "S-" + now().toString(36).uppercase() + "-" + (sessions.size + 1)

    companion object {
        val SEED = listOf("P-07", "P-12", "P-18")
        val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true; allowSpecialFloatingPointValues = true }

        fun patientId(number: String) = "P-" + number.trim()

        /** Two digits, not already used. */
        fun validatePatientNumber(number: String, existing: List<String>): String? {
            val n = number.trim()
            if (!Regex("\\d{2}").matches(n)) return "Enter a two-digit patient number (e.g. 21)"
            if (n == "00") return "00 is not a valid patient number"
            if (patientId(n) in existing) return "${patientId(n)} already exists — choose another number"
            return null
        }

        /** Builds a calibration session from a finished protocol. */
        fun fromProtocol(
            id: String, patientId: String, r: ProtocolResult, startTime: Long, series: AngleSeries?, savedAtRelMs: Long,
            zeroOffsets: Map<String, Float> = emptyMap(),
            fistValues: Map<String, Float> = emptyMap(),
        ): Session = Session(
            zeroOffsets = zeroOffsets,
            fistValues = fistValues,
            id = id, patientId = patientId, bodyPart = r.part, kind = SessionKind.CALIBRATION,
            startTime = startTime, durationMs = r.durationMs,
            captures = r.channels.map { JointCapture(it.channelId, it.label, it.passed, it.captured, it.romMin, it.romMax, it.retried) },
            events = r.events.map { SessionEvent(it.tMs, it.type.name, it.text, it.channelId) } +
                SessionEvent(savedAtRelMs, "SAVED", "Saved for $patientId"),
            series = series,
        )
    }
}
