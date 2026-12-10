package edu.itu.softsensors.highthree.data

import edu.itu.softsensors.highthree.vision.BodyPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NewSessionPlanTest {
    private val patients = listOf(Patient("P-07"), Patient("P-12"), Patient("P-18"))
    private fun sess(id: String, pid: String, t: Long) = Session(id, pid, BodyPart.HAND_R, SessionKind.CALIBRATION, t, 1000)

    @Test fun defaultPatientPrefersLastUsed() {
        assertEquals("P-12", NewSessionPlan.defaultPatient("P-12", patients, listOf(sess("S-1", "P-18", 5))))
    }

    @Test fun defaultPatientFallsBackToNewestSessionThenFirst() {
        val ss = listOf(sess("S-1", "P-07", 1), sess("S-2", "P-18", 9), sess("S-3", "GONE", 20))
        assertEquals("P-18", NewSessionPlan.defaultPatient("DELETED", patients, ss))
        assertEquals("P-07", NewSessionPlan.defaultPatient(null, patients, emptyList()))
        assertNull(NewSessionPlan.defaultPatient(null, emptyList(), emptyList()))
    }

    @Test fun choicesAndTargets() {
        assertEquals(7, NewSessionPlan.CHOICES.size)
        assertEquals(NewSessionTarget.Guided(BodyPart.HAND_R), NewSessionPlan.target(MeasureChoice.HAND_R))
        assertEquals(NewSessionTarget.Guided(BodyPart.LEG_L), NewSessionPlan.target(MeasureChoice.LEG_L))
        assertEquals(NewSessionTarget.Squat, NewSessionPlan.target(MeasureChoice.SQUAT))
        assertEquals(MeasureChoice.ARM_L, NewSessionPlan.defaultChoice(BodyPart.ARM_L))
        assertEquals(MeasureChoice.HAND_R, NewSessionPlan.defaultChoice(BodyPart.AUTO))
        assertEquals(MeasureChoice.HAND_R, NewSessionPlan.defaultChoice(null))
    }

    @Test fun orderedNewestFirstWithHighlightOnTop() {
        val ss = listOf(sess("A", "P-07", 1), sess("B", "P-07", 30), sess("C", "P-12", 20))
        assertEquals(listOf("B", "C", "A"), NewSessionPlan.ordered(ss).map { it.id })
        // a squat demo session keeps the recording's (older) start time but still shows on top right after saving
        assertEquals(listOf("A", "B", "C"), NewSessionPlan.ordered(ss, "A").map { it.id })
        assertEquals(listOf("B", "C", "A"), NewSessionPlan.ordered(ss, "missing").map { it.id })
    }
}
