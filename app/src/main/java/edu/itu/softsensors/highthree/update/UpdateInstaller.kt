package edu.itu.softsensors.highthree.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import edu.itu.softsensors.highthree.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val versionName: String) : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val percent: Int) : UpdateState
    data class NeedsPermission(val info: UpdateInfo) : UpdateState
    data class Ready(val info: UpdateInfo) : UpdateState
    data class Failed(val reason: String, val info: UpdateInfo? = null) : UpdateState
}

/**
 * Self-update from our server: fetch version.json, download the APK into cacheDir/updates/,
 * verify size + sha256, hand it to the system installer via FileProvider. Same debug key → installs over the app.
 */
class UpdateInstaller(private val app: Context, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state
    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    /** versionCode the user dismissed on Home (✕); the banner stays hidden for that version only. */
    val dismissedCode = MutableStateFlow(prefs.getInt("dismissed", 0))
    private var job: Job? = null
    private var startupDone = false

    val currentName: String get() = BuildConfig.VERSION_NAME
    private val currentCode: Int get() = BuildConfig.VERSION_CODE
    private val dir get() = File(app.cacheDir, "updates").apply { mkdirs() }

    /** Once per launch, background, silent on any error / offline. */
    fun checkOnStartup() {
        if (startupDone) return
        startupDone = true
        check(silent = true)
    }

    /** Settings › Check for updates (shows the result). */
    fun check(silent: Boolean = false) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            val before = _state.value
            if (!silent) _state.value = UpdateState.Checking
            val text = try { httpGet(UpdateChecker.url(System.currentTimeMillis())) } catch (e: Exception) {
                Log.i(TAG, "update check failed: ${e.javaClass.simpleName} ${e.message}")
                _state.value = if (silent) before else UpdateState.Failed("offline")
                return@launch
            }
            when (val r = UpdateChecker.check(text, currentCode)) {
                is CheckResult.Newer -> { _state.value = UpdateState.Available(r.info); cleanup(keep = r.info) }
                is CheckResult.UpToDate -> { _state.value = UpdateState.UpToDate(currentName); cleanup(keep = null) }
                is CheckResult.Invalid -> if (!silent) _state.value = UpdateState.Failed("invalid") else _state.value = before
            }
            Log.i(TAG, "update check: current $currentCode → ${_state.value}")
        }
    }

    fun dismiss(info: UpdateInfo) {
        prefs.edit().putInt("dismissed", info.versionCode).apply()
        dismissedCode.value = info.versionCode
    }

    /** Download (if needed) + verify, then open the installer (or the "install unknown apps" page first). */
    fun install(info: UpdateInfo) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            val f = apkFile(info)
            try {
                if (!(f.exists() && verify(f, info))) {
                    download(info, f)
                    if (!verify(f, info)) { f.delete(); _state.value = UpdateState.Failed("checksum", info); return@launch }
                }
            } catch (e: Exception) {
                Log.w(TAG, "update download failed: ${e.message}")
                _state.value = UpdateState.Failed("download", info)
                return@launch
            }
            _state.value = UpdateState.Ready(info)
            withContext(Dispatchers.Main) { launchInstaller(info) }
        }
    }

    /** Called from MainActivity.onResume: continue after the user allowed installs from this app. */
    fun onResume() {
        val st = _state.value
        if (st is UpdateState.NeedsPermission && app.packageManager.canRequestPackageInstalls()) launchInstaller(st.info)
    }

    private fun launchInstaller(info: UpdateInfo) {
        if (!app.packageManager.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedsPermission(info)
            app.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", apkFile(info))
        _state.value = UpdateState.Ready(info)
        app.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun apkFile(info: UpdateInfo) = File(dir, "highthree-${info.versionCode}.apk")

    private fun cleanup(keep: UpdateInfo?) {
        dir.listFiles()?.filter { keep == null || it.name != apkFile(keep).name }?.forEach { it.delete() }
    }

    private fun download(info: UpdateInfo, out: File) {
        _state.value = UpdateState.Downloading(info, 0)
        val c = open(info.apk, readTimeoutMs = 20_000)
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
            val total = info.size
            var done = 0L
            var lastPct = -1
            val tmp = File(out.path + ".part")
            c.inputStream.use { ins ->
                tmp.outputStream().use { os ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        os.write(buf, 0, n)
                        done += n
                        if (done > total) throw IllegalStateException("larger than announced")
                        val pct = (done * 100 / total).toInt()
                        if (pct != lastPct) { lastPct = pct; _state.value = UpdateState.Downloading(info, pct) }
                    }
                }
            }
            if (!tmp.renameTo(out)) throw IllegalStateException("rename failed")
        } finally {
            c.disconnect()
        }
    }

    private fun verify(f: File, info: UpdateInfo): Boolean {
        if (f.length() != info.size) return false
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { ins ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = ins.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) } == info.sha256
    }

    private fun httpGet(url: String): String {
        val c = open(url, readTimeoutMs = 5_000)
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** Follows redirects manually too (HttpURLConnection refuses http↔https hops, e.g. the short link). */
    private fun open(url: String, readTimeoutMs: Int): HttpURLConnection {
        var u = URL(url)
        repeat(5) {
            val c = (u.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000; readTimeout = readTimeoutMs; instanceFollowRedirects = true
                setRequestProperty("User-Agent", "HighThree/${BuildConfig.VERSION_NAME}")
            }
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: return c
                c.disconnect()
                u = URL(u, loc)
            } else return c
        }
        throw IllegalStateException("too many redirects")
    }

    companion object { const val TAG = "HT" }
}
