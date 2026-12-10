package edu.itu.softsensors.highthree.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.util.Log
import android.util.Range
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import edu.itu.softsensors.highthree.data.CameraFacing
import edu.itu.softsensors.highthree.vision.LandmarkEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** What the camera actually runs with (logged by the autotest). */
data class CameraInfo(
    val fpsRange: String = "-",
    val availableRanges: String = "-",
    val analysisSize: String = "-",
    val previewSize: String = "-",
)

/**
 * App-wide camera: ImageAnalysis (RGBA_8888, keep-only-latest, ~640x480) feeding [LandmarkEngine] stays bound while
 * the activity is started, so tracking runs on every screen; the Preview surface is attached only where a camera
 * view is shown (Track, guided poses, Record). Both use cases request a fixed 30 fps AE range when the camera offers
 * one, so a dim room does not drop delivery to 15 fps.
 */
class CameraSession(private val context: Context, private val engine: LandmarkEngine) {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val selector43 = ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        .build()
    /** Analysis only needs ~VGA: MediaPipe downsamples to 256 px anyway and bitmap conversion scales with pixels. */
    private val selectorAnalysis = ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        .setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
        .build()

    private var preview: Preview = buildPreview(null)
    private var analysis: ImageAnalysis = buildAnalysis(null)

    private val _bound = MutableStateFlow(false)
    val bound: StateFlow<Boolean> = _bound.asStateFlow()
    private val _info = MutableStateFlow(CameraInfo())
    val info: StateFlow<CameraInfo> = _info.asStateFlow()
    private var provider: ProcessCameraProvider? = null
    private var boundFacing: CameraFacing? = null
    private var boundOwner: LifecycleOwner? = null

    @OptIn(ExperimentalCamera2Interop::class)
    private fun buildPreview(range: Range<Int>?): Preview {
        val b = Preview.Builder().setResolutionSelector(selector43)
        if (range != null) Camera2Interop.Extender(b).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, range)
        return b.build()
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun buildAnalysis(range: Range<Int>?): ImageAnalysis {
        val b = ImageAnalysis.Builder()
            .setResolutionSelector(selectorAnalysis)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
        if (range != null) Camera2Interop.Extender(b).setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, range)
        return b.build().also { it.setAnalyzer(executor, engine) }
    }

    /** Supported AE fps ranges of the first camera with this lens facing, and the one we pick. */
    private fun fpsRanges(facing: CameraFacing): Pair<List<Range<Int>>, Range<Int>?> = try {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val want = if (facing == CameraFacing.FRONT) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == want }
        val ranges = id?.let { cm.getCameraCharacteristics(it).get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) }
            ?.toList() ?: emptyList()
        val pick = FpsRangePicker.pick(ranges.map { it.lower to it.upper })?.let { Range(it.first, it.second) }
        ranges to pick
    } catch (e: Exception) {
        Log.w(LandmarkEngine.TAG, "fps range query failed: ${e.message}")
        emptyList<Range<Int>>() to null
    }

    fun bind(owner: LifecycleOwner, facing: CameraFacing) {
        if (boundOwner === owner && boundFacing == facing && _bound.value) return
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val p = future.get()
                provider = p
                p.unbindAll()
                val sel = if (facing == CameraFacing.FRONT) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val chosen = if (p.hasCamera(sel)) sel else if (facing == CameraFacing.FRONT) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                val usedFacing = if (chosen == CameraSelector.DEFAULT_FRONT_CAMERA) CameraFacing.FRONT else CameraFacing.BACK
                val (ranges, range) = fpsRanges(usedFacing)
                analysis.clearAnalyzer()
                preview = buildPreview(range)
                analysis = buildAnalysis(range)
                attached?.let { preview.setSurfaceProvider(it.surfaceProvider) }
                p.bindToLifecycle(owner, chosen, preview, analysis)
                boundFacing = facing; boundOwner = owner
                _info.value = CameraInfo(
                    fpsRange = range?.let { "${it.lower}-${it.upper}" } ?: "default",
                    availableRanges = ranges.joinToString(",") { "${it.lower}-${it.upper}" },
                    analysisSize = analysis.resolutionInfo?.resolution?.let { "${it.width}x${it.height}" } ?: "?",
                    previewSize = preview.resolutionInfo?.resolution?.let { "${it.width}x${it.height}" } ?: "?",
                )
                Log.i(LandmarkEngine.TAG, "camera bound: ${_info.value}")
                _bound.value = true
            } catch (e: Exception) {
                Log.e(LandmarkEngine.TAG, "camera bind failed: ${e.message}")
                _bound.value = false
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun unbind() {
        provider?.unbindAll()
        boundFacing = null; boundOwner = null
        _bound.value = false
        engine.markStopped()
    }

    private var attached: PreviewView? = null

    /** The newest camera view wins; navigating between two camera screens attaches the new one before the old disposes. */
    fun attachPreview(view: PreviewView) {
        attached = view
        preview.setSurfaceProvider(view.surfaceProvider)
    }

    fun detachPreview(view: PreviewView) {
        if (attached !== view) return
        attached = null
        preview.setSurfaceProvider(null)
    }
}
