package edu.itu.softsensors.highthree.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Contents of https://highthree.ahyildiz.com/version.json (written by tools/release_app.ps1). */
@Serializable
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apk: String,
    val sha256: String,
    val size: Long,
    val notes: String = "",
)

sealed interface CheckResult {
    data class Newer(val info: UpdateInfo) : CheckResult
    data class UpToDate(val remote: UpdateInfo) : CheckResult
    data class Invalid(val reason: String) : CheckResult
}

/** Pure parse + compare (no Android imports, JVM-tested). */
object UpdateChecker {
    const val VERSION_URL = "https://highthree.ahyildiz.com/version.json"
    private val json = Json { ignoreUnknownKeys = true; isLenient = false }
    private val HEX64 = Regex("^[0-9a-fA-F]{64}$")

    /** Cache-busting URL (the server sends no no-cache header). */
    fun url(nowMillis: Long) = "$VERSION_URL?t=$nowMillis"

    fun parse(text: String): UpdateInfo? = try {
        val i = json.decodeFromString(UpdateInfo.serializer(), text)
        if (i.versionCode <= 0 || i.size <= 0 || !HEX64.matches(i.sha256) ||
            !(i.apk.startsWith("https://") || i.apk.startsWith("http://")) || i.versionName.isBlank()
        ) null else i.copy(sha256 = i.sha256.lowercase())
    } catch (_: Exception) {
        null
    }

    fun check(text: String, currentCode: Int): CheckResult {
        val i = parse(text) ?: return CheckResult.Invalid("malformed version.json")
        return if (i.versionCode > currentCode) CheckResult.Newer(i) else CheckResult.UpToDate(i)
    }

    fun isNewer(info: UpdateInfo, currentCode: Int) = info.versionCode > currentCode
}
