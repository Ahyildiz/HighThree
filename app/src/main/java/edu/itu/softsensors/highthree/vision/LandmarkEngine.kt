package edu.itu.softsensors.highthree.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.Category
import com.google.mediapipe.tasks.components.containers.Landmark
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import edu.itu.softsensors.highthree.data.DelegatePref
import edu.itu.softsensors.highthree.data.PoseModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

data class EngineConfig(
    val poseModel: PoseModel = PoseModel.FULL,
    val delegate: DelegatePref = DelegatePref.GPU,
    val frontCamera: Boolean = true,
)

/**
 * Wraps MediaPipe PoseLandmarker (33 pts) + HandLandmarker (21 pts x 2) in LIVE_STREAM mode.
 * Feed it CameraX frames (it is an [ImageAnalysis.Analyzer]); read [frames].
 *
 * Frame path (tuned for fps):
 * - the analyzer thread copies the RGBA_8888 plane straight into a pooled, reused Bitmap (no YUV conversion, no
 *   per-frame allocation, no pixel rotation/mirroring) and never waits for a model;
 * - each model has a [Lane]: its own landmarker, executor, one-frame-in-flight gate and a "latest frame" slot.
 *   A newer frame replaces an older pending one, and a model that finishes picks up the newest pending frame at once;
 * - rotation goes to MediaPipe via [ImageProcessingOptions]; landmarks come back in the raw buffer's frame and are
 *   mapped to the upright (front: mirrored) view by [FrameTransform].
 * [plan] says which models are needed for the current body-part selection; the other one is not run at all.
 */
class LandmarkEngine(private val context: Context) : ImageAnalysis.Analyzer {

    private val _frames = MutableStateFlow(TrackingFrame.EMPTY)
    val frames: StateFlow<TrackingFrame> = _frames.asStateFlow()

    @Volatile private var pose: PoseLandmarker? = null
    @Volatile private var hand: HandLandmarker? = null
    @Volatile var config: EngineConfig = EngineConfig(); private set
    /** User's "L/R wrong? Swap" override (AppSettings.swapHands); flips live hand sides only, never the geometry. */
    @Volatile var swapHands: Boolean = false
    @Volatile var delegateInUse: String = "-"; private set
    @Volatile var lastLoadMs: Long = 0; private set
    @Volatile var plan: ModelPlan = ModelPlan.BOTH; private set

    /** A reusable frame buffer; [refs] counts the lanes (pending or in flight) plus the writer holding it. */
    private class Slot {
        var bmp: Bitmap? = null
        var ts = 0L
        var rot = 0
        var mirrored = false
        val refs = AtomicInteger(0)
    }

    private val pool = Array(POOL) { Slot() }
    private var packed: ByteBuffer? = null
    private fun release(s: Slot) { s.refs.decrementAndGet() }

    /** One model's pipeline: newest pending frame + one in flight. */
    private inner class Lane(val name: String, private val exec: ExecutorService, private val send: (Slot) -> Unit) {
        val pending = AtomicReference<Slot?>(null)
        val busy = AtomicBoolean(false)
        @Volatile var sentAt = 0L
        val inFlight = ConcurrentHashMap<Long, Pair<Slot, Long>>()

        fun offer(s: Slot) {
            s.refs.incrementAndGet()
            pending.getAndSet(s)?.let { release(it) }
            pump()
        }

        fun pump() {
            while (true) {
                if (!busy.compareAndSet(false, true)) return
                val s = pending.getAndSet(null)
                if (s == null) {
                    busy.set(false)
                    if (pending.get() == null) return else continue
                }
                val now = SystemClock.elapsedRealtimeNanos()
                inFlight[s.ts] = s to now
                sentAt = SystemClock.elapsedRealtime()
                exec.execute {
                    try { send(s) } catch (e: Exception) { finish(s.ts); onError(name, e) }
                }
                return
            }
        }

        /** Called with a result (or failure) for [ts]; returns the frame and its send time. */
        fun finish(ts: Long): Pair<Slot, Long>? {
            val e = inFlight.remove(ts)
            e?.first?.let { release(it) }
            busy.set(false)
            pump()
            return e
        }

        /** A result that never came (should not happen) must not stall the lane forever. */
        fun unstickIfOlderThan(ms: Long) {
            if (busy.get() && SystemClock.elapsedRealtime() - sentAt > ms) {
                Log.w(TAG, "$name lane stuck > $ms ms, resetting")
                inFlight.keys.toList().forEach { finish(it) }
                if (inFlight.isEmpty()) { busy.set(false); pump() }
            }
        }

        fun clear() {
            pending.getAndSet(null)?.let { release(it) }
            inFlight.values.forEach { release(it.first) }
            inFlight.clear()
            busy.set(false)
        }
    }

    private val poseLane = Lane("pose", Executors.newSingleThreadExecutor { r -> Thread(r, "ht-pose") }) { s ->
        val p = pose ?: error("pose not loaded")
        p.detectAsync(BitmapImageBuilder(s.bmp!!).build(), ipo(s.rot), s.ts)
    }
    private val handLane = Lane("hand", Executors.newSingleThreadExecutor { r -> Thread(r, "ht-hand") }) { s ->
        val h = hand ?: error("hand not loaded")
        h.detectAsync(BitmapImageBuilder(s.bmp!!).build(), ipo(s.rot), s.ts)
    }

    private var lastTs = 0L
    private var frameNo = 0L
    private val handedness = HandednessSmoother()

    val poseStats = LatencyStats()
    val handStats = LatencyStats()
    /** Camera buffer -> reusable Bitmap copy time. */
    val convertStats = LatencyStats()
    private val poseRate = RateMeter()
    private val handRate = RateMeter()
    private val cameraRate = RateMeter()
    /** Distinct camera frames that produced a result (any model) per second = the tracking fps. */
    private val trackRate = RateMeter()
    @Volatile private var lastEmittedTs = 0L
    @Volatile var droppedNoBuffer = 0; private set

    fun cameraFps() = cameraRate.rate()
    fun poseFps() = poseRate.rate()
    fun handFps() = handRate.rate()
    fun trackingFps() = trackRate.rate()

    /** Switch which models run. Results of a model that is switched off are dropped so nothing stale is shown. */
    fun setPlan(p: ModelPlan) {
        if (p == plan) return
        plan = p
        if (!p.pose) { latestPose = null; latestPoseWorld = null; poseRate.clear() }
        if (!p.hand) { latestHands = emptyList(); handedness.reset(); handRate.clear() }
        trackRate.clear()
    }

    @Volatile private var latestPose: List<Lm>? = null
    @Volatile private var latestPoseWorld: List<Lm>? = null
    @Volatile private var latestHands: List<HandResult> = emptyList()
    @Volatile private var lastPoseMs = 0f
    @Volatile private var lastHandMs = 0f
    @Volatile private var imgW = 0
    @Volatile private var imgH = 0
    @Volatile private var lastError: String? = null

    val isLoaded get() = pose != null && hand != null

    /** (Re)creates both landmarkers. Returns load time in ms. GPU falls back to CPU automatically. */
    @Synchronized
    fun start(cfg: EngineConfig): Long {
        if (isLoaded && cfg == config) return lastLoadMs
        if (isLoaded && cfg.poseModel == config.poseModel && cfg.delegate == config.delegate) {
            config = cfg // only the camera side changed: no model reload
            return lastLoadMs
        }
        close()
        gpuErrors = 0; anyResult = false
        config = cfg
        val t0 = SystemClock.elapsedRealtime()
        val wantGpu = cfg.delegate == DelegatePref.GPU
        val ok = wantGpu && runCatching { create(Delegate.GPU) }.onFailure {
            Log.w(TAG, "GPU delegate failed, falling back to CPU: ${it.message}")
        }.isSuccess
        if (!ok) {
            try {
                create(Delegate.CPU)
            } catch (e: Exception) {
                lastError = "Model load failed: ${e.message}"
                Log.e(TAG, "model load failed", e)
                _frames.value = TrackingFrame(error = lastError)
            }
        }
        lastLoadMs = SystemClock.elapsedRealtime() - t0
        return lastLoadMs
    }

    private fun create(d: Delegate) {
        val p = PoseLandmarker.createFromOptions(
            context,
            PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(config.poseModel.asset).setDelegate(d).build())
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumPoses(1)
                .setMinPoseDetectionConfidence(0.5f)
                .setMinPosePresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setResultListener(::onPose)
                .setErrorListener { e -> onError("pose", e) }
                .build(),
        )
        val h = try {
            HandLandmarker.createFromOptions(
                context,
                HandLandmarker.HandLandmarkerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath(HAND_MODEL).setDelegate(d).build())
                    .setRunningMode(RunningMode.LIVE_STREAM)
                    .setNumHands(2)
                    .setMinHandDetectionConfidence(0.5f)
                    .setMinHandPresenceConfidence(0.5f)
                    .setMinTrackingConfidence(0.5f)
                    .setResultListener(::onHand)
                    .setErrorListener { e -> onError("hand", e) }
                    .build(),
            )
        } catch (e: Exception) {
            p.close(); throw e
        }
        pose = p; hand = h
        delegateInUse = d.name
        lastError = null
    }

    @Synchronized
    fun close() {
        runCatching { pose?.close() }
        runCatching { hand?.close() }
        pose = null; hand = null
        poseLane.clear(); handLane.clear()
        latestPose = null; latestPoseWorld = null; latestHands = emptyList()
        handedness.reset()
        resetStats()
        _frames.value = TrackingFrame.EMPTY
    }

    fun resetStats() {
        poseStats.clear(); handStats.clear(); convertStats.clear()
        poseRate.clear(); handRate.clear(); cameraRate.clear(); trackRate.clear()
        droppedNoBuffer = 0
    }

    /** Runs on the camera's analyzer thread; never waits for a model. */
    override fun analyze(image: ImageProxy) {
        try {
            cameraRate.tick(SystemClock.elapsedRealtime())
            if (pose == null || hand == null) return
            val pl = plan
            val n = frameNo++
            val wantPose = pl.pose && (pl.poseStride <= 1 || !pl.hand || n % pl.poseStride == 0L)
            val wantHand = pl.hand
            if (!wantPose && !wantHand) return
            poseLane.unstickIfOlderThan(STUCK_MS); handLane.unstickIfOlderThan(STUCK_MS)

            val slot = pool.firstOrNull { it.refs.compareAndSet(0, 1) } // writer hold
            if (slot == null) { droppedNoBuffer++; return }
            val tc = SystemClock.elapsedRealtimeNanos()
            try {
                copyInto(slot, image)
            } catch (e: Exception) {
                Log.w(TAG, "frame copy failed: ${e.message}")
                release(slot); return
            }
            convertStats.add((SystemClock.elapsedRealtimeNanos() - tc) / 1e6f)
            slot.rot = image.imageInfo.rotationDegrees
            slot.mirrored = config.frontCamera
            slot.ts = nextTs()
            FrameTransform.uprightSize(image.width, image.height, slot.rot).let { (w, h) -> imgW = w; imgH = h }
            if (wantPose) poseLane.offer(slot)
            if (wantHand) handLane.offer(slot)
            release(slot) // drop the writer hold; lanes keep their own refs
        } finally {
            image.close()
        }
    }

    /** RGBA_8888 plane -> reused ARGB_8888 Bitmap (same byte layout), repacking only if rows are padded. */
    private fun copyInto(slot: Slot, image: ImageProxy) {
        val w = image.width; val h = image.height
        var b = slot.bmp
        if (b == null || b.width != w || b.height != h) {
            b?.recycle()
            b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            slot.bmp = b
        }
        val plane = image.planes[0]
        val src = plane.buffer
        src.rewind()
        val row = w * 4
        if (plane.rowStride == row && plane.pixelStride == 4) {
            b!!.copyPixelsFromBuffer(src)
        } else {
            var dst = packed
            if (dst == null || dst.capacity() != row * h) { dst = ByteBuffer.allocateDirect(row * h); packed = dst }
            dst!!.clear()
            val rowBuf = src.duplicate()
            for (y in 0 until h) {
                rowBuf.limit(y * plane.rowStride + row).position(y * plane.rowStride)
                dst.put(rowBuf)
            }
            dst.rewind()
            b!!.copyPixelsFromBuffer(dst)
        }
    }

    @Synchronized private fun nextTs(): Long {
        val t = maxOf(SystemClock.uptimeMillis(), lastTs + 1)
        lastTs = t
        return t
    }

    private fun onPose(r: PoseLandmarkerResult, input: com.google.mediapipe.framework.image.MPImage) {
        val sent = poseLane.finish(r.timestampMs())
        sent?.let {
            lastPoseMs = (SystemClock.elapsedRealtimeNanos() - it.second) / 1e6f
            poseStats.add(lastPoseMs)
        }
        if (plan.pose) {
            val rot = sent?.first?.rot ?: 0; val mir = sent?.first?.mirrored ?: config.frontCamera
            latestPose = r.landmarks().firstOrNull()?.map { mapLm(it.toLm(), rot, mir) }
            latestPoseWorld = r.worldLandmarks().firstOrNull()?.map { it.toLm() }
            poseRate.tick(SystemClock.elapsedRealtime())
        }
        anyResult = true
        emit(r.timestampMs())
    }

    private fun onHand(r: HandLandmarkerResult, input: com.google.mediapipe.framework.image.MPImage) {
        val sent = handLane.finish(r.timestampMs())
        sent?.let {
            lastHandMs = (SystemClock.elapsedRealtimeNanos() - it.second) / 1e6f
            handStats.add(lastHandMs)
        }
        if (plan.hand) {
            val rot = sent?.first?.rot ?: 0; val mir = sent?.first?.mirrored ?: config.frontCamera
            // label -> anatomical side per camera facing (+ user Swap override), exactly once, here; geometry keeps the raw label
            val front = config.frontCamera; val swap = swapHands
            val raw = convertHands(r, imageMirrored = false) { HandednessSmoother.liveSide(it, front, swap) }.map { hr ->
                hr.copy(landmarks = hr.landmarks.map { mapLm(it, rot, mir) })
            }
            latestHands = handedness.update(raw)
            handRate.tick(SystemClock.elapsedRealtime())
        }
        anyResult = true
        emit(r.timestampMs())
    }

    @Volatile private var gpuErrors = 0
    @Volatile private var anyResult = false

    private fun onError(model: String, e: Exception) {
        lastError = "$model: ${e.message}"
        Log.w(TAG, "landmarker error $lastError")
        // GPU can fail at inference time rather than at creation: fall back to CPU once if it never produced a result.
        if (delegateInUse == "GPU" && !anyResult && ++gpuErrors == 3) {
            Log.w(TAG, "GPU delegate keeps failing at runtime, switching to CPU")
            val cpu = config.copy(delegate = DelegatePref.CPU)
            Thread { start(cpu) }.start()
        }
    }

    @Synchronized
    private fun emit(ts: Long) {
        // pose and hand results arrive on different threads; count each camera frame once
        if (ts > lastEmittedTs) { lastEmittedTs = ts; trackRate.tick(SystemClock.elapsedRealtime()) }
        val f = TrackingFrame(
            timestampMs = ts,
            pose = latestPose,
            poseWorld = latestPoseWorld,
            hands = latestHands,
            poseMs = lastPoseMs,
            handMs = lastHandMs,
            fps = trackRate.rate(),
            imageWidth = imgW,
            imageHeight = imgH,
            running = true,
            delegate = delegateInUse,
            poseModel = config.poseModel.label,
            error = lastError,
        )
        _frames.value = f.copy(visibleParts = PartVisibility.visibleParts(f))
    }

    /** Marks the stream as stopped (camera unbound) without unloading models. */
    fun markStopped() { _frames.value = _frames.value.copy(running = false, hands = emptyList(), pose = null, poseWorld = null, visibleParts = emptySet(), fps = 0f) }

    companion object {
        const val TAG = "HT"
        const val HAND_MODEL = "hand_landmarker.task"
        private const val POOL = 6
        private const val STUCK_MS = 1500L

        /**
         * How MediaPipe's rotation option behaves (checked on-device by the autotest "rotation_check"):
         * [IPO_SIGN] = +1 means pass CameraX rotationDegrees as-is, -1 negated, 0 = no rotation option at all (the
         * detectors are rotation-robust; on tasks-vision 1.2.3 any non-zero IPO rotation made pose find nothing on
         * this phone). [OUTPUT_IN_RAW_FRAME] = landmarks come back in the un-rotated input frame and are rotated by us.
         */
        @Volatile var IPO_SIGN = 0
        @Volatile var OUTPUT_IN_RAW_FRAME = true

        private val ipoCache = ConcurrentHashMap<Int, ImageProcessingOptions>()
        fun ipo(rotationDeg: Int): ImageProcessingOptions {
            val d = (((IPO_SIGN * rotationDeg) % 360) + 360) % 360
            return ipoCache.getOrPut(d) { ImageProcessingOptions.builder().setRotationDegrees(d).build() }
        }

        fun mapLm(lm: Lm, rot: Int, mirror: Boolean): Lm =
            FrameTransform.toUpright(lm, if (OUTPUT_IN_RAW_FRAME) rot else 0, mirror)

        fun uprightBitmap(image: ImageProxy, mirror: Boolean): Bitmap {
            val src = image.toBitmap()
            val rot = image.imageInfo.rotationDegrees
            if (rot == 0 && !mirror) return src
            val m = Matrix()
            m.postRotate(rot.toFloat())
            if (mirror) m.postScale(-1f, 1f)
            return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        }

        fun rotateBitmap(src: Bitmap, deg: Int): Bitmap {
            val m = Matrix(); m.postRotate(deg.toFloat())
            return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        }

        fun NormalizedLandmark.toLm() = Lm(
            x(), y(), z(),
            minOf(visibility().orElse(1f), presence().orElse(1f)),
        )

        fun Landmark.toLm() = Lm(x(), y(), z(), minOf(visibility().orElse(1f), presence().orElse(1f)))

        /**
         * Converts MediaPipe hands; [sideOf] maps the raw label to the anatomical side (live: per camera facing via
         * [HandednessSmoother.liveSide]; self-test selfie images: label as-is). Geometry always follows the raw label.
         */
        fun convertHands(
            r: HandLandmarkerResult,
            imageMirrored: Boolean,
            sideOf: (String?) -> Side = { HandednessSmoother.anatomicalSide(it, imageMirrored) },
        ): List<HandResult> {
            val out = ArrayList<HandResult>()
            val lms = r.landmarks(); val world = r.worldLandmarks(); val hd = r.handedness()
            for (i in lms.indices) {
                val cat: Category? = hd.getOrNull(i)?.firstOrNull()
                val side = sideOf(cat?.categoryName())
                out += HandResult(
                    side = side,
                    score = cat?.score() ?: 0f,
                    landmarks = lms[i].map { it.toLm() },
                    world = world.getOrNull(i)?.map { it.toLm() } ?: emptyList(),
                    imageMirrored = imageMirrored,
                    geometryRight = HandednessSmoother.geometryRight(cat?.categoryName()),
                )
            }
            return out
        }
    }
}

/** IMAGE-mode landmarkers for the headless self-test (one image at a time, synchronous). */
class ImageModeLandmarkers(context: Context, poseModel: PoseModel, delegate: DelegatePref) : AutoCloseable {
    val pose: PoseLandmarker
    val hand: HandLandmarker
    val delegateInUse: String
    val poseLoadMs: Long
    val handLoadMs: Long

    init {
        fun build(d: Delegate): Triple<PoseLandmarker, Long, Pair<HandLandmarker, Long>> {
            val t0 = SystemClock.elapsedRealtime()
            val p = PoseLandmarker.createFromOptions(
                context,
                PoseLandmarker.PoseLandmarkerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath(poseModel.asset).setDelegate(d).build())
                    .setRunningMode(RunningMode.IMAGE).setNumPoses(1).build(),
            )
            val t1 = SystemClock.elapsedRealtime()
            val h = try {
                HandLandmarker.createFromOptions(
                    context,
                    HandLandmarker.HandLandmarkerOptions.builder()
                        .setBaseOptions(BaseOptions.builder().setModelAssetPath(LandmarkEngine.HAND_MODEL).setDelegate(d).build())
                        .setRunningMode(RunningMode.IMAGE).setNumHands(2).build(),
                )
            } catch (e: Exception) { p.close(); throw e }
            return Triple(p, t1 - t0, h to (SystemClock.elapsedRealtime() - t1))
        }
        val r = if (delegate == DelegatePref.GPU) {
            runCatching { build(Delegate.GPU) to "GPU" }.getOrElse {
                Log.w(LandmarkEngine.TAG, "GPU (IMAGE mode) failed, CPU fallback: ${it.message}")
                build(Delegate.CPU) to "CPU"
            }
        } else build(Delegate.CPU) to "CPU"
        pose = r.first.first; poseLoadMs = r.first.second
        hand = r.first.third.first; handLoadMs = r.first.third.second
        delegateInUse = r.second
    }

    /** Runs both models on [bmp] (already upright, treated as a selfie image). */
    fun detect(bmp: Bitmap, poseStats: LatencyStats?, handStats: LatencyStats?): TrackingFrame {
        val mp = BitmapImageBuilder(bmp).build()
        val t0 = SystemClock.elapsedRealtimeNanos()
        val pr = pose.detect(mp)
        val t1 = SystemClock.elapsedRealtimeNanos()
        val hr = hand.detect(mp)
        val t2 = SystemClock.elapsedRealtimeNanos()
        val poseMs = (t1 - t0) / 1e6f; val handMs = (t2 - t1) / 1e6f
        poseStats?.add(poseMs); handStats?.add(handMs)
        with(LandmarkEngine) {
            val f = TrackingFrame(
                timestampMs = SystemClock.uptimeMillis(),
                pose = pr.landmarks().firstOrNull()?.map { it.toLm() },
                poseWorld = pr.worldLandmarks().firstOrNull()?.map { it.toLm() },
                hands = convertHands(hr, imageMirrored = true),
                poseMs = poseMs, handMs = handMs,
                imageWidth = bmp.width, imageHeight = bmp.height,
                delegate = delegateInUse,
            )
            return f.copy(visibleParts = PartVisibility.visibleParts(f))
        }
    }

    /** Pose on [bmp] with a MediaPipe rotation option (for the rotation self-check). */
    fun poseWithRotation(bmp: Bitmap, rotationDeg: Int): List<Lm>? = with(LandmarkEngine) {
        val opt = ImageProcessingOptions.builder().setRotationDegrees(rotationDeg).build()
        pose.detect(BitmapImageBuilder(bmp).build(), opt).landmarks().firstOrNull()?.map { it.toLm() }
    }

    override fun close() { runCatching { pose.close() }; runCatching { hand.close() } }
}
