package edu.itu.softsensors.highthree.ui.components

import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edu.itu.softsensors.highthree.LocalContainer
import edu.itu.softsensors.highthree.data.CameraFacing
import edu.itu.softsensors.highthree.ui.overlay.GhostPose
import edu.itu.softsensors.highthree.ui.overlay.SkeletonOverlay
import edu.itu.softsensors.highthree.ui.theme.Accent

/**
 * Camera preview + skeleton overlay for the currently measured part. Mirroring: front-camera frames are
 * analysed mirrored (selfie view, like PreviewView's default); "Mirror preview" off flips both back.
 */
@Composable
fun CameraView(modifier: Modifier = Modifier, ghost: GhostPose? = null, content: @Composable BoxScope.() -> Unit = {}) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val settings by c.settings.state.collectAsStateWithLifecycle()
    val frame by c.engine.frames.collectAsStateWithLifecycle()
    val angles by c.hub.angles.collectAsStateWithLifecycle()
    val flip = settings.camera == CameraFacing.FRONT && !settings.mirrorPreview
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    DisposableEffect(previewView) {
        c.camera.attachPreview(previewView)
        onDispose { c.camera.detachPreview(previewView) }
    }
    Box(modifier.background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = if (flip) -1f else 1f })
        val labels = if (angles.part?.isHand == true) angles.channels else angles.values
        SkeletonOverlay(
            frame = frame, part = angles.part, labels = labels, showLabels = settings.showAngleLabels,
            flipX = flip, accent = Accent, modifier = Modifier.fillMaxSize(), ghost = ghost,
        )
        content()
    }
}
