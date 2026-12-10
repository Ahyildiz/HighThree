package edu.itu.softsensors.highthree

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import edu.itu.softsensors.highthree.data.CameraFacing
import edu.itu.softsensors.highthree.ui.AppNav
import edu.itu.softsensors.highthree.ui.LocalLang
import edu.itu.softsensors.highthree.ui.LocalStrings
import edu.itu.softsensors.highthree.ui.Strings
import edu.itu.softsensors.highthree.ui.components.CameraView
import edu.itu.softsensors.highthree.ui.components.TabHeader
import edu.itu.softsensors.highthree.ui.theme.HighThreeTheme
import edu.itu.softsensors.highthree.vision.EngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("no container") }

class MainActivity : ComponentActivity() {
    private val container get() = (application as HighThreeApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val c = container
        c.cameraGranted.value = hasCamera()
        val autotest = intent?.getBooleanExtra("autotest", false) == true
        val test = if (autotest) AutoTest(applicationContext, c) else null
        if (autotest && android.os.Build.VERSION.SDK_INT >= 27) {
            // headless runs: the camera only streams while the activity is visible, so show over the lock screen
            // (does not unlock the device) and keep the screen on for the run
            setShowWhenLocked(true); setTurnScreenOn(true)
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        // Engine config follows settings (model / delegate / camera); camera binding follows permission + facing.
        lifecycleScope.launch {
            c.settings.state.map { EngineConfig(it.poseModel, it.delegate, it.camera == CameraFacing.FRONT) }
                .distinctUntilChanged()
                .collect { cfg -> withContext(Dispatchers.Default) { c.engine.start(cfg) } }
        }
        lifecycleScope.launch {
            c.settings.state.map { it.swapHands }.distinctUntilChanged().collect { c.engine.swapHands = it }
        }
        lifecycleScope.launch {
            c.cameraGranted.collect { if (it) bindCamera() }
        }
        lifecycleScope.launch {
            c.settings.state.map { it.camera }.distinctUntilChanged().collect { if (c.cameraGranted.value) { c.camera.unbind(); bindCamera() } }
        }

        setContent {
            val settings by c.settings.state.collectAsStateWithLifecycle()
            CompositionLocalProvider(
                LocalContainer provides c,
                LocalStrings provides Strings.of(settings.language),
                LocalLang provides settings.language,
            ) {
                HighThreeTheme(settings.theme) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        if (test != null) AutoTestScreen(test) else AppNav(startTab = intent?.getStringExtra("screen"))
                    }
                }
            }
        }

        if (test != null && AutoTest.running.compareAndSet(false, true)) {
            // app-wide scope: the launcher/SystemUI may recreate this activity mid-run (seen after package updates)
            val self = java.lang.ref.WeakReference(this)
            c.scope.launch {
                try {
                    test.run(c.cameraGranted.value)
                } catch (t: Throwable) {
                    Log.e(AutoTest.TAG, "AUTOTEST crashed: ${t.message}", t)
                    Log.i(AutoTest.TAG, "AUTOTEST DONE (with crash)")
                } finally {
                    AutoTest.running.set(false)
                }
                withContext(Dispatchers.Main) { self.get()?.takeIf { !it.isDestroyed }?.finish() }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        container.cameraGranted.value = hasCamera()
        if (container.cameraGranted.value) bindCamera()
    }

    override fun onResume() {
        super.onResume()
        container.updates.onResume() // continue a self-update after "Allow from this source"
    }

    override fun onStop() {
        super.onStop()
        container.engine.markStopped() // CameraX pauses with the lifecycle; Home must not show a stale "Tracking"
    }

    private fun bindCamera() = container.camera.bind(this, container.settings.state.value.camera)

    private fun hasCamera() = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
}

@Composable
private fun AutoTestScreen(test: AutoTest) {
    val c = LocalContainer.current
    val lines by test.lines.collectAsStateWithLifecycle()
    val granted by c.cameraGranted.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TabHeader("Self-test")
        if (granted) CameraView(Modifier.fillMaxWidth().aspectRatio(3f / 4f))
        Column(Modifier.padding(16.dp)) {
            lines.forEach { Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
        }
    }
}
