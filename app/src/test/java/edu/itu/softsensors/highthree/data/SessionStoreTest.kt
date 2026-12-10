package edu.itu.softsensors.highthree.data

import edu.itu.softsensors.highthree.calib.ChannelResult
import edu.itu.softsensors.highthree.calib.EventType
import edu.itu.softsensors.highthree.calib.ProtoEvent
import edu.itu.softsensors.highthree.calib.ProtocolResult
import edu.itu.softsensors.highthree.vision.BodyPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class SessionStoreTest {
    private fun tmp() = Files.createTempDirectory("htstore").toFile().apply { deleteOnExit() }

    @Test fun seedsThreePatients() {
        val s = SessionStore(tmp())
        assertEquals(listOf("P-07", "P-12", "P-18"), s.patients.map { it.id })
    }

    @Test fun addPatientValidation() {
        val s = SessionStore(tmp())
        assertNotNull(s.addPatient("7", null))           // not two digits
        assertNotNull(s.addPatient("ab", null))
        assertTrue(s.addPatient("12", null)!!.contains("already exists")) // duplicate
        assertNull(s.addPatient("21", "ak"))
        assertEquals("AK", s.patients.last().initials)
        assertTrue(s.addPatient("21", null)!!.contains("already exists"))
        assertNotNull(s.addPatient("22", "1234"))
    }

    @Test fun jsonRoundTrip() {
        val dir = tmp()
        val s = SessionStore(dir, now = { 1_700_000_000_000 })
        s.addPatient("33", "YK")
        val r = ProtocolResult(
            BodyPart.HAND_R,
            listOf(
                ChannelResult("index", "index", true, mapOf("open" to 5f, "fist" to 88.5f), 2f, 95f, retried = true),
                ChannelResult("thumb", "thumb", false, mapOf("open" to 3f), null, null, false),
            ),
            listOf(ProtoEvent(0, EventType.START, "start"), ProtoEvent(18_000, EventType.WARNING, "Check your index", "index")),
            92_000,
        )
        val series = AngleSeries(listOf(0L, 33L, 66L), mapOf("index" to listOf(1f, null, 3.5f), "thumb" to listOf(Float.NaN, 2f, 2f)))
        val sess = SessionStore.fromProtocol("S-1", "P-12", r, 1_700_000_000_000, series, 92_500)
        s.saveSession(sess)
        s.saveSession(sess.copy(id = "S-2", kind = SessionKind.RECORDING, captures = emptyList()))

        val reloaded = SessionStore(dir)
        assertEquals(4, reloaded.patients.size)
        assertEquals(2, reloaded.sessions.size)
        val back = reloaded.session("S-1")!!
        assertEquals(sess.copy(series = null), back.copy(series = null))
        assertEquals(sess.series!!.tMs, back.series!!.tMs)
        assertEquals(listOf(1f, null, 3.5f), back.series!!.values["index"])
        assertTrue(back.series!!.values.getValue("thumb")[0]!!.isNaN())
        assertEquals("SAVED", back.events.last().type)
        assertEquals(1, back.passed); assertEquals(2, back.total)
        assertEquals(2f to 95f, back.rom()["index"])
        assertEquals(listOf("S-1", "S-2"), reloaded.sessionsFor("P-12").map { it.id })
        assertEquals(BodyPart.HAND_R, back.bodyPart)
    }

    @Test fun recordingRomFromSeries() {
        val s = Session("S", "P-07", BodyPart.ARM_L, SessionKind.RECORDING, 0, 1000,
            series = AngleSeries(listOf(0, 1, 2), mapOf("elbow" to listOf(10f, null, 80f))))
        assertEquals(10f to 80f, s.rom()["elbow"])
    }

    @Test fun corruptFileFallsBackToSeed() {
        val dir = tmp()
        java.io.File(dir, "highthree_store.json").writeText("{not json")
        val s = SessionStore(dir)
        assertEquals(3, s.patients.size)
        assertTrue(java.io.File(dir, "highthree_store.json.corrupt").exists())
    }
}
