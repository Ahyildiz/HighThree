package edu.itu.softsensors.highthree.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    private val sha = "AB" + "0".repeat(62)
    private fun json(code: Int, extra: String = "") =
        """{"versionCode": $code, "versionName": "0.1.$code", "apk": "https://s.ahyildiz.com/highthree-apk",
           "sha256": "$sha", "size": 1234567, "notes": "Self-update from the server"$extra}"""

    @Test fun newerVersionIsOffered() {
        val r = UpdateChecker.check(json(3), currentCode = 2)
        assertTrue(r is CheckResult.Newer)
        val i = (r as CheckResult.Newer).info
        assertEquals("0.1.3", i.versionName)
        assertEquals(1234567L, i.size)
        assertEquals(sha.lowercase(), i.sha256)
        assertEquals("Self-update from the server", i.notes)
    }

    @Test fun sameVersionIsUpToDate() {
        assertTrue(UpdateChecker.check(json(2), 2) is CheckResult.UpToDate)
    }

    @Test fun olderVersionIsUpToDate() {
        assertTrue(UpdateChecker.check(json(1), 2) is CheckResult.UpToDate)
    }

    @Test fun unknownKeysAreIgnoredAndNotesOptional() {
        assertTrue(UpdateChecker.check(json(5, """, "minSdk": 26"""), 2) is CheckResult.Newer)
        val noNotes = """{"versionCode":4,"versionName":"0.1.4","apk":"https://x/y","sha256":"$sha","size":10}"""
        assertEquals("", UpdateChecker.parse(noNotes)!!.notes)
    }

    @Test fun malformedJsonIsInvalid() {
        for (bad in listOf(
            "", "not json", "{", "<html>404</html>", "{}",
            """{"versionCode":"x","versionName":"a","apk":"https://x","sha256":"$sha","size":1}""",
            """{"versionCode":3,"versionName":"0.1.3","apk":"https://x","sha256":"abc","size":1}""",
            """{"versionCode":3,"versionName":"0.1.3","apk":"ftp://x","sha256":"$sha","size":1}""",
            """{"versionCode":3,"versionName":"0.1.3","apk":"https://x","sha256":"$sha","size":0}""",
        )) {
            assertNull(bad, UpdateChecker.parse(bad))
            assertTrue(bad, UpdateChecker.check(bad, 2) is CheckResult.Invalid)
        }
    }

    @Test fun urlIsCacheBusted() {
        assertEquals("https://highthree.ahyildiz.com/version.json?t=42", UpdateChecker.url(42))
    }
}
