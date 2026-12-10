package edu.itu.softsensors.highthree.data

import edu.itu.softsensors.highthree.vision.BodyPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class FreeMovementTest {
    private fun tmp() = Files.createTempDirectory("htfree").toFile().apply { deleteOnExit() }

    @Test fun titleDefaultsToFreeMovement() {
        assertEquals("Free movement", FreeMovement.title(null))
        assertEquals("Free movement", FreeMovement.title("   "))
        assertEquals("Reach to shelf", FreeMovement.title("  Reach to shelf "))
        assertEquals(NewSessionTarget.Free(BodyPart.ARM_R, "Free movement"), NewSessionPlan.freeTarget(BodyPart.ARM_R, ""))
    }

    @Test fun romSummaryIgnoresGapsAndNaN() {
        val s = AngleSeries(
            listOf(0L, 33L, 66L, 99L),
            mapOf(
                "elbow" to listOf(12f, null, 95.5f, 40f),
                "shoulder" to listOf(Float.NaN, 20f, 30f, null),
                "wrist" to listOf(null, null, null, null),
            ),
        )
        val r = FreeMovement.romSummary(s)
        assertEquals(listOf("elbow", "shoulder"), r.map { it.id })
        assertEquals(12f, r[0].min); assertEquals(95.5f, r[0].max); assertEquals(83.5f, r[0].rom, 1e-4f); assertEquals(3, r[0].samples)
        assertEquals(10f, r[1].rom, 1e-4f); assertEquals(2, r[1].samples)
    }

    @Test fun downsampleKeepsAtMostTenHz() {
        // 30 fps for 3 s (with jitter) -> ≤ 10 rows per second, rows ≥ 100 ms apart, columns aligned
        val t = (0 until 90).map { it * 33L + (it % 3) }
        val s = AngleSeries(t, mapOf("a" to t.map { it.toFloat() }, "b" to t.map { if (it % 2 == 0L) null else 1f }))
        val d = FreeMovement.downsample(s)
        assertTrue("${d.tMs.size} rows", d.tMs.size in 28..30)
        // no 1 s window holds more than 10 rows, and no two rows share a 100 ms bucket
        d.tMs.groupBy { it / 1000 }.values.forEach { assertTrue(it.size <= 10) }
        assertEquals(d.tMs.size, d.tMs.map { it / 100 }.distinct().size)
        assertEquals(0L, d.tMs.first())
        assertEquals(d.tMs.map { it.toFloat() }, d.values["a"])
        assertEquals(d.tMs.size, d.values.getValue("b").size)
        // already ≤ 10 Hz -> unchanged
        val slow = AngleSeries(listOf(0L, 100L, 250L), mapOf("a" to listOf(1f, 2f, 3f)))
        assertEquals(slow, FreeMovement.downsample(slow))
        assertEquals(AngleSeries(), FreeMovement.downsample(AngleSeries()))
    }

    @Test fun buildAndRoundTrip() {
        val dir = tmp()
        val store = SessionStore(dir, now = { 1_700_000_000_000 })
        val t = (0 until 300).map { it * 20L }  // 50 Hz, 6 s
        val series = AngleSeries(t, mapOf("elbow" to t.map { (it / 60f) }, "shoulder" to t.map { 15f }))
        val sess = FreeMovement.build(
            "S-F1", "P-07", BodyPart.ARM_L, "Reach to shelf", 1_700_000_000_000, 6_000, series,
            marksMs = listOf(4_000, 2_500), labels = mapOf("elbow" to "Elbow"),
        )
        assertEquals(SessionKind.FREE_MOVEMENT, sess.kind)
        assertEquals("Reach to shelf", sess.title)
        assertEquals(listOf("START", "MARK", "MARK", "STOP", "SAVED"), sess.events.map { it.type })
        assertEquals(listOf(0L, 2_500L, 4_000L, 6_000L, 6_000L), sess.events.map { it.tMs })
        // ROM from the full-rate series, trace ≤ 10 Hz
        assertEquals(0f to 5980f / 60f, sess.rom()["elbow"])
        assertEquals("Elbow", sess.captures.first { it.id == "elbow" }.label)
        assertTrue(sess.series!!.tMs.size <= 61)
        store.saveSession(sess)

        val back = SessionStore(dir).session("S-F1")!!
        assertEquals(sess, back)
        assertEquals("S-F1", NewSessionPlan.ordered(SessionStore(dir).sessions, "S-F1").first().id)
    }

    @Test fun oldStoreFilesStillLoad() {
        // a store written before free-movement sessions existed: no "title", only the old kinds
        val dir = tmp()
        java.io.File(dir, "highthree_store.json").writeText(
            """{"patients":[{"id":"P-07","createdAt":1}],"sessions":[{"id":"S-1","patientId":"P-07","bodyPart":"ARM_L",""" +
                """"kind":"RECORDING","startTime":5,"durationMs":1000,"series":{"tMs":[0,500],"values":{"elbow":[10.0,70.0]}}}]}""",
        )
        val s = SessionStore(dir)
        assertEquals(1, s.sessions.size)
        val old = s.session("S-1")!!
        assertNull(old.title)
        assertEquals(10f to 70f, old.rom()["elbow"])
        assertTrue(!java.io.File(dir, "highthree_store.json.corrupt").exists())
    }
}
