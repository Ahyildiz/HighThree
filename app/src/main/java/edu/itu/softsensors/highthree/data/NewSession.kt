package edu.itu.softsensors.highthree.data

import edu.itu.softsensors.highthree.vision.BodyPart

/** What the Sessions › "+ New session" chooser can start (no Android imports: JVM-tested). */
enum class MeasureChoice(val label: String, val labelTr: String, val part: BodyPart?) {
    HAND_L("Hand L · guided 5 poses", "Sol el · rehberli 5 poz", BodyPart.HAND_L),
    HAND_R("Hand R · guided 5 poses", "Sağ el · rehberli 5 poz", BodyPart.HAND_R),
    ARM_L("Arm L · guided", "Sol kol · rehberli", BodyPart.ARM_L),
    ARM_R("Arm R · guided", "Sağ kol · rehberli", BodyPart.ARM_R),
    LEG_L("Leg L · guided", "Sol bacak · rehberli", BodyPart.LEG_L),
    LEG_R("Leg R · guided", "Sağ bacak · rehberli", BodyPart.LEG_R),
    SQUAT("Squat · textile leg sleeve", "Çömelme · tekstil bacak kılıfı", null);

    val isSquat get() = this == SQUAT
}

/** First-level choice in the chooser. */
enum class SessionType(val label: String, val labelTr: String) {
    GUIDED("Guided calibration", "Rehberli kalibrasyon"),
    FREE("Free movement", "Serbest hareket"),
}

/** Where "Start" goes: the guided Prepare screen with [part] preselected, the Squat intro, or free-movement recording. */
sealed interface NewSessionTarget {
    data class Guided(val part: BodyPart) : NewSessionTarget
    data object Squat : NewSessionTarget
    data class Free(val part: BodyPart, val title: String) : NewSessionTarget
}

object NewSessionPlan {
    val CHOICES = MeasureChoice.entries.toList()

    fun freeTarget(part: BodyPart, name: String?): NewSessionTarget = NewSessionTarget.Free(part, FreeMovement.title(name))

    /** Default patient: the last-used one if it still exists, else the owner of the newest session, else the first patient. */
    fun defaultPatient(last: String?, patients: List<Patient>, sessions: List<Session>): String? {
        val ids = patients.map { it.id }.toSet()
        if (last != null && last in ids) return last
        sessions.sortedByDescending { it.startTime }.firstOrNull { it.patientId in ids }?.let { return it.patientId }
        return patients.firstOrNull()?.id
    }

    /** Default measurement: the hand/limb last picked in Track if it is concrete, else Hand R. */
    fun defaultChoice(selected: BodyPart?): MeasureChoice =
        CHOICES.firstOrNull { it.part != null && it.part == selected } ?: MeasureChoice.HAND_R

    fun target(choice: MeasureChoice): NewSessionTarget =
        choice.part?.let { NewSessionTarget.Guided(it) } ?: NewSessionTarget.Squat

    /** Sessions list order: newest first; the [highlight]ed (just saved) session is forced to the top. */
    fun ordered(sessions: List<Session>, highlight: String? = null): List<Session> {
        val sorted = sessions.sortedByDescending { it.startTime }
        val h = sorted.firstOrNull { it.id == highlight } ?: return sorted
        return listOf(h) + (sorted - h)
    }
}
