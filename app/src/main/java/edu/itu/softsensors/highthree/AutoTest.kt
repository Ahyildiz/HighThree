package edu.itu.softsensors.highthree

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.util.Log
import edu.itu.softsensors.highthree.ui.overlay.Ghosts
import edu.itu.softsensors.highthree.ui.overlay.OverlayBitmapRenderer
import edu.itu.softsensors.highthree.ui.overlay.OverlayGeometry
import edu.itu.softsensors.highthree.ui.overlay.OverlayTiming
import edu.itu.softsensors.highthree.vision.BodyPart
import edu.itu.softsensors.highthree.vision.EngineConfig
import edu.itu.softsensors.highthree.vision.FrameTransform
import edu.itu.softsensors.highthree.vision.LandmarkEngine
import edu.itu.softsensors.highthree.vision.HandResult
import edu.itu.softsensors.highthree.vision.ImageModeLandmarkers
import edu.itu.softsensors.highthree.vision.JointAngles
import edu.itu.softsensors.highthree.vision.LatencyStats
import edu.itu.softsensors.highthree.vision.Lm
import edu.itu.softsensors.highthree.vision.PartVisibility
import edu.itu.softsensors.highthree.vision.Side
import edu.itu.softsensors.highthree.vision.TrackingFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Headless self-test: `adb shell am start -n edu.itu.softsensors.highthree/.MainActivity --ez autotest true`.
 * Logs one line per section to logcat tag HT, then "AUTOTEST DONE". Never throws: failures are logged.
 */
class AutoTest(private val context: Context, private val c: AppContainer) {
    val lines = MutableStateFlow(listOf<String>())

    /** Full report also goes to a file, so a wrapped logcat buffer never loses the head of the run. */
    private val reportFile = java.io.File(context.getExternalFilesDir(null) ?: context.filesDir, "autotest.log").also { it.writeText("") }

    private fun log(s: String) {
        Log.i(TAG, s)
        lines.value = lines.value + s
        runCatching { reportFile.appendText(s + "\n") }
    }

    private inline fun section(name: String, block: () -> Unit) {
        try { block() } catch (t: Throwable) { log("$name FAILED: ${t.javaClass.simpleName}: ${t.message}") }
    }

    suspend fun run(cameraGranted: Boolean) {
        val t0 = SystemClock.elapsedRealtime()
        val st = c.settings.state.value
        log("AUTOTEST START device=${Build.MANUFACTURER} ${Build.MODEL} sdk=${Build.VERSION.SDK_INT} poseModel=${st.poseModel.label} delegate=${st.delegate}")
        section("hand_calib") {
            val v = c.hub.lastValidation
            log("hand_calib " + if (v.isEmpty()) "defaults only (no user points)" else v.entries.joinToString(" | ") { "${it.key}: ${it.value.describe()}" })
        }

        section("squat") { squatSection() }
        section("new_session") { newSessionSection() }

        var im: ImageModeLandmarkers? = null
        section("model_load_ms") {
            val tl = SystemClock.elapsedRealtime()
            im = ImageModeLandmarkers(context, st.poseModel, st.delegate)
            val imageTotal = SystemClock.elapsedRealtime() - tl
            val live = c.engine.start(EngineConfig(st.poseModel, st.delegate, frontCamera = st.camera == edu.itu.softsensors.highthree.data.CameraFacing.FRONT))
            log("model_load_ms image: pose=${im!!.poseLoadMs} hand=${im!!.handLoadMs} total=$imageTotal (${im!!.delegateInUse}) | live: $live (${c.engine.delegateInUse})")
        }

        val poseImg = LatencyStats(); val handImg = LatencyStats()
        var lastFrame: TrackingFrame? = null
        for (name in listOf("test_hand.jpg", "test_body.jpg")) {
            section("image $name") {
                val lm = im ?: error("models not loaded")
                val bmp = context.assets.open(name).use { BitmapFactory.decodeStream(it) } ?: error("cannot decode")
                var f: TrackingFrame? = null
                repeat(5) { f = lm.detect(bmp, poseImg, handImg) }
                val fr = f!!
                lastFrame = fr
                if (name == "test_hand.jpg") log("hand_open_check image: " + handOpenCheck(fr))
                val part = PartVisibility.resolveAuto(fr)
                val ang = part?.let { JointAngles.compute(it, fr) } ?: emptyMap()
                val sample = if (part?.isHand == true) JointAngles.channels(part, ang) else ang
                log(
                    "image $name ${bmp.width}x${bmp.height}: pose=${if (fr.pose != null) "yes" else "no"} hands=${fr.hands.size} " +
                        "parts=${fr.visibleParts.joinToString(",") { it.name }.ifEmpty { "none" }} auto=${part?.name ?: "none"} " +
                        "angles=${fmt(sample)}" + if (fr.pose == null && fr.hands.isEmpty()) " (no detection on this image - logged, not fatal)" else "",
                )
            }
        }
        log("pose_ms(avg/p95) image=${poseImg.summary()}")
        log("hand_ms(avg/p95) image=${handImg.summary()}")

        section("overlay_ms") {
            val f = lastFrame?.takeIf { it.pose != null || it.hands.isNotEmpty() } ?: syntheticFrame()
            val bmp = Bitmap.createBitmap(1080, 1440, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            val stats = LatencyStats()
            val part = PartVisibility.resolveAuto(f) ?: BodyPart.HAND_R
            val labels = JointAngles.compute(part, f).let { if (part.isHand) JointAngles.channels(part, it) else it }
            val ghost = Ghosts.hand(mapOf("index" to 60f), Side.RIGHT)
            repeat(100) {
                val t = System.nanoTime()
                val m = OverlayGeometry.build(f, part, labels, true, 1080f, 1440f, false, ghost)
                canvas.drawColor(android.graphics.Color.BLACK)
                OverlayBitmapRenderer.draw(canvas, m, 0xFFFF5A1F.toInt())
                stats.add((System.nanoTime() - t) / 1e6f)
            }
            bmp.recycle()
            log("overlay_ms(avg/p95) offscreen=${stats.summary()} segs+dots for ${part.name}")
        }
        section("rotation_check") { rotationCheck(im ?: error("models not loaded")) }
        im?.close()

        if (!cameraGranted) {
            log("live: skipped (CAMERA permission not granted; grant with: adb shell pm grant edu.itu.softsensors.highthree android.permission.CAMERA)")
        } else {
            section("live") {
                c.engine.resetStats(); OverlayTiming.stats.clear()
                val parts = HashSet<BodyPart>()
                var frames = 0
                var lastTs = 0L
                val first = withTimeoutOrNull(4000) { while (!c.engine.frames.value.running) delay(50); true }
                if (first == null) log("live: no camera frames within 4 s (camera bound=${c.camera.bound.value})")
                val ci = c.camera.info.value
                log("camera: ae_fps_range=${ci.fpsRange} (available ${ci.availableRanges}) analysis=${ci.analysisSize} preview=${ci.previewSize}")
                val start = SystemClock.elapsedRealtime()
                var handFrame: TrackingFrame? = null
                val jointSum = LinkedHashMap<String, Float>(); var handN = 0
                var curlSum = 0f; var curlN = 0
                while (SystemClock.elapsedRealtime() - start < LIVE_MS) {
                    val f = c.engine.frames.value
                    if (f.timestampMs != lastTs) {
                        frames++; lastTs = f.timestampMs; parts += f.visibleParts
                        f.hands.firstOrNull { it.world.size == 21 }?.let { h ->
                            handFrame = f
                            val hp = if (h.side == Side.LEFT) BodyPart.HAND_L else BodyPart.HAND_R
                            JointAngles.compute(hp, f.copy(hands = listOf(h))).forEach { (k, v) -> jointSum[k] = (jointSum[k] ?: 0f) + v }
                            handN++
                            JointAngles.curlAlongNormal(h.world, h.rightHandedGeometry).takeIf { !it.isNaN() }?.let { curlSum += it; curlN++ }
                        }
                    }
                    delay(20)
                }
                log("hand_open_check live: " + (handFrame?.let { handOpenCheck(it) } ?: "no hand in view during the run"))
                if (handN > 0) {
                    log("hand_joints live mean over $handN frames: " + jointSum.entries.joinToString(" ") { "%s=%.0f".format(it.key.replace("_", ""), it.value / handN) })
                    log("hand_sign_check curl·normal=%.3f (n=%d) -> %s".format(curlSum / maxOf(curlN, 1), curlN,
                        when { curlN == 0 -> "n/a"; curlSum / curlN > 0.02f -> "OK (curl toward palm)"; curlSum / curlN < -0.02f -> "SIGN SUSPECT"; else -> "flat hand, inconclusive" }))
                }
                val secs = (SystemClock.elapsedRealtime() - start) / 1000f
                val f = c.engine.frames.value
                val a = c.hub.angles.value
                log("pose_ms(avg/p95) live=${c.engine.poseStats.summary()}")
                log("hand_ms(avg/p95) live=${c.engine.handStats.summary()}")
                log("overlay_ms(avg/p95) live=${OverlayTiming.stats.summary()}")
                log("convert_ms(avg/p95) live=${c.engine.convertStats.summary()}")
                log(
                    "fps live (%s, plan=%s): tracking=%.1f camera=%.1f pose=%.1f hand=%.1f updates=%.1f/s over %.1f s (delegate=%s)".format(
                        c.settings.state.value.selectedPart.name, c.engine.plan.label, f.fps, c.engine.cameraFps(),
                        c.engine.poseFps(), c.engine.handFps(), frames / secs, secs, f.delegate,
                    ),
                )
                log("detected parts live=${parts.joinToString(",") { it.name }.ifEmpty { "none" }} current=${a.part?.name ?: "none"} inView=${a.inView}")
                log("sample angles live=${fmt(if (a.part?.isHand == true) a.channels else a.values)}")
            }
            section("fps_per_mode") {
                val results = ArrayList<Pair<BodyPart, Float>>()
                for (mode in BodyPart.SELECTABLE) {
                    results += mode to measureMode(mode)
                }
                // AUTO fallback: hand every frame, pose every 2nd — only worth it if AUTO misses the target
                val auto = results.first { it.first == BodyPart.AUTO }.second
                if (auto < FPS_TARGET) {
                    c.hub.autoPoseStride.value = 2
                    measureMode(BodyPart.AUTO, tag = "AUTO(pose/2)")
                    c.hub.autoPoseStride.value = edu.itu.softsensors.highthree.TrackingHub.AUTO_POSE_STRIDE
                }
                c.hub.override.value = null
                val minFps = results.minOf { it.second }
                log("fps SUMMARY " + results.joinToString(" ") { "%s=%.1f".format(it.first.name, it.second) } +
                    " min=%.1f -> %s".format(minFps, if (minFps >= FPS_TARGET) "PASS" else "BELOW 25"))
            }
        }
        log("AUTOTEST DONE total_ms=${SystemClock.elapsedRealtime() - t0} report=${reportFile.absolutePath}")
    }

    /**
     * Verifies how MediaPipe's rotation option behaves: rotates the upright test image 90° CCW (a raw buffer CameraX
     * would tag rotationDegrees=90), runs pose with IPO 90 and 270, and compares against the upright result with the
     * landmarks read either as already-upright or as raw-frame (then rotated by FrameTransform). Applies the best match.
     */
    private fun rotationCheck(lm: ImageModeLandmarkers) {
        val up = context.assets.open("test_body.jpg").use { BitmapFactory.decodeStream(it) } ?: error("cannot decode")
        val ref = lm.poseWithRotation(up, 0) ?: error("no pose on upright test image")
        val raw = edu.itu.softsensors.highthree.vision.LandmarkEngine.rotateBitmap(up, -90)
        val vis = ref.indices.filter { ref[it].visibility > 0.5f }
        fun err(out: List<Lm>?, rotateBack: Boolean): Float {
            if (out == null) return Float.NaN
            return vis.map { i ->
                val o = if (rotateBack) FrameTransform.toUpright(out[i], 90, false) else out[i]
                kotlin.math.hypot(o.x - ref[i].x, o.y - ref[i].y)
            }.average().toFloat()
        }
        data class Opt(val ipo: Int, val rawFrame: Boolean, val e: Float)
        val opts = listOf(0, 90, 270).flatMap { d ->
            val out = lm.poseWithRotation(raw, d)
            listOf(Opt(d, false, err(out, false)), Opt(d, true, err(out, true)))
        }
        val diag = listOf(0, 90, 180, 270).joinToString(" ") { d -> "raw@$d=" + (if (lm.poseWithRotation(raw, d) != null) "y" else "n") } +
            " up@0=" + (if (lm.poseWithRotation(up, 0) != null) "y" else "n") + " raw=${raw.width}x${raw.height}"
        val best = opts.filter { !it.e.isNaN() }.minByOrNull { it.e } ?: error("no pose on rotated image ($diag)")
        LandmarkEngine.IPO_SIGN = when (best.ipo) { 0 -> 0; 90 -> 1; else -> -1 }
        LandmarkEngine.OUTPUT_IN_RAW_FRAME = best.rawFrame
        log("rotation_check " + opts.joinToString(" ") { "ipo%d/%s=%.3f".format(it.ipo, if (it.rawFrame) "raw" else "up", it.e) } +
            " -> IPO_SIGN=${LandmarkEngine.IPO_SIGN} RAW_FRAME=${best.rawFrame} (err=%.3f, %s) [%s]".format(best.e, if (best.e < 0.03f) "OK" else "CHECK", diag))
    }

    /** Pins the selection to [mode], lets the plan settle, then measures the live tracking fps for [MODE_MS]. */
    private suspend fun measureMode(mode: BodyPart, tag: String = mode.name): Float {
        c.hub.override.value = mode
        delay(MODE_SETTLE_MS)
        c.engine.resetStats()
        delay(MODE_MS)
        val e = c.engine
        val fps = e.trackingFps()
        fun ms(s: LatencyStats) = if (s.count() == 0) "-" else "%.1f/%.1f".format(s.avg(), s.p95())
        log(
            "fps %s [%s] trk=%.1f cam=%.1f p=%.1f h=%.1f ms p=%s h=%s cv=%s drop=%d".format(
                tag, e.plan.label, fps, e.cameraFps(), e.poseFps(), e.handFps(),
                ms(e.poseStats), ms(e.handStats), ms(e.convertStats), e.droppedNoBuffer,
            ),
        )
        return fps
    }

    /**
     * Wearable demo · Squat: opens the demo (assets + video player), runs the two-pose calibration over the
     * bundled recording (accelerated: data time, every sample in order, exactly what the screen feeds), reports the
     * captures, r / MAE per joint and timings. Nothing is saved to the patient store.
     */
    private suspend fun squatSection() {
        val t0 = SystemClock.elapsedRealtime()
        val text = context.assets.open("squat/squat.json").bufferedReader().use { it.readText() }
        val tRead = SystemClock.elapsedRealtime()
        val d = edu.itu.softsensors.highthree.calib.SquatData.parse(text)
        val tParse = SystemClock.elapsedRealtime()
        log("squat data: ${d.n} samples @ %.2f Hz, %d kB, read %d ms, parse %d ms; alignment offset %.2f s (paper r knee %.3f hip %.3f)".format(
            d.meta.video.fps, text.length / 1000, tRead - t0, tParse - tRead, d.meta.alignment.offsetS, d.meta.alignment.rKnee, d.meta.alignment.rHip))
        // video: prepare time of the bundled clip
        val player = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { edu.itu.softsensors.highthree.ui.screens.SquatPlayer(context, loop = false) }
        val ok = withTimeoutOrNull(4000) { while (!player.prepared) delay(20); true }
        log("squat video: ${if (ok == true) "prepared in ${player.prepareMs} ms, duration ${player.durationMs} ms" else "NOT prepared within 4 s"} (${d.meta.video.w}x${d.meta.video.h})")
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { player.release() }
        // calibration through the same holder the screens use
        val demo = c.squat
        val tc = SystemClock.elapsedRealtime()
        demo.start()
        var fed = 0
        for (i in 0 until demo.data.n) {
            fed++
            if (demo.feed(i) !is edu.itu.softsensors.highthree.calib.SquatState.Capturing) break
        }
        val st = demo.state.value
        val calMs = SystemClock.elapsedRealtime() - tc
        val cal = demo.calibrator
        for (cap in listOfNotNull(cal?.stand, cal?.squat)) {
            log("squat capture ${cap.pose.id}: at %.2f s (clip), %d samples, knee %.1f pF -> %.1f°, hip %.1f pF -> %.1f°".format(
                cap.tMs / 1000f, cap.samples, cap.pf.getValue("knee"), cap.deg.getValue("knee"), cap.pf.getValue("hip"), cap.deg.getValue("hip")))
        }
        val done = st as? edu.itu.softsensors.highthree.calib.SquatState.Done
        if (done == null) { log("squat calibration: NOT done (state=${st?.javaClass?.simpleName}) after $fed samples"); return }
        val tf = SystemClock.elapsedRealtime()
        val f = demo.fits(done.cal)
        val fitMs = SystemClock.elapsedRealtime() - tf
        for (j in edu.itu.softsensors.highthree.calib.SQUAT_JOINTS) {
            val sf = f.sensor.getValue(j); val cf = f.camera.getValue(j)
            log("squat $j: sensor(calibrated) vs markers r=%.3f MAE=%.1f° | MediaPipe vs markers r=%.3f MAE=%.1f° (n=%d)".format(sf.r, sf.mae, cf.r, cf.mae, sf.n))
        }
        val pass = f.sensor.values.all { it.r >= 0.85f }
        log("squat timings: calibration %d ms for %d samples (%.3f ms/sample), stats %d ms, section %d ms -> %s".format(
            calMs, fed, calMs.toFloat() / fed, fitMs, SystemClock.elapsedRealtime() - t0, if (pass) "PASS (r >= 0.85 both joints)" else "CHECK (r < 0.85)"))
    }

    /**
     * Sessions › New session › Hand R › Start. The camera flow can't be driven headless, so this checks
     * the chooser's logic and routing (default patient, Hand R -> guided Prepare with HAND_R preselected) and that the
     * guided session it starts belongs to the chosen patient. Nothing is saved; previous state is restored.
     */
    private fun newSessionSection() {
        val t0 = System.nanoTime()
        val d = c.store.data.value
        val keepLast = c.lastPatient.value
        val pid = edu.itu.softsensors.highthree.data.NewSessionPlan.defaultPatient(keepLast, d.patients, d.sessions)
        val choices = edu.itu.softsensors.highthree.data.NewSessionPlan.CHOICES
        val choice = edu.itu.softsensors.highthree.data.MeasureChoice.HAND_R
        val target = edu.itu.softsensors.highthree.data.NewSessionPlan.target(choice)
        val routeOk = target == edu.itu.softsensors.highthree.data.NewSessionTarget.Guided(BodyPart.HAND_R)
        val squatOk = edu.itu.softsensors.highthree.data.NewSessionPlan.target(edu.itu.softsensors.highthree.data.MeasureChoice.SQUAT) ==
            edu.itu.softsensors.highthree.data.NewSessionTarget.Squat
        val tChooser = (System.nanoTime() - t0) / 1e6
        var guidedOk = false
        val tg = System.nanoTime()
        if (pid != null) {
            c.lastPatient.value = pid
            val g = c.startGuided(BodyPart.HAND_R)
            guidedOk = g.patientId == pid && g.part == BodyPart.HAND_R && edu.itu.softsensors.highthree.calib.Protocols.forPart(g.part).size == 5
            c.stopGuided()
            c.lastPatient.value = keepLast
        }
        val tGuided = (System.nanoTime() - tg) / 1e6
        val top = d.sessions.maxByOrNull { it.startTime }?.id
        val orderOk = top == null || edu.itu.softsensors.highthree.data.NewSessionPlan.ordered(d.sessions, top).first().id == top
        val pass = routeOk && squatOk && orderOk && (pid == null || guidedOk)
        log("new_session chooser: %d choices, patient=%s, Hand R -> %s, Squat -> %s; guided start owner=%s (5 poses %s); list top ok=%s; chooser %.2f ms, guided start %.1f ms -> %s".format(
            choices.size, pid ?: "none", if (routeOk) "guided Prepare(HAND_R)" else "WRONG $target", if (squatOk) "squat intro" else "WRONG",
            if (pid == null) "skipped (no patients)" else pid, if (guidedOk) "ok" else "FAIL", orderOk, tChooser, tGuided, if (pass) "PASS" else "FAIL"))
    }

    /** Per-finger channels (untared, and tared with the stored zero) for every hand in [f]. */
    private fun handOpenCheck(f: TrackingFrame): String {
        if (f.hands.isEmpty()) return "no hand detected"
        return f.hands.joinToString(" | ") { h ->
            val part = if (h.side == Side.LEFT) BodyPart.HAND_L else BodyPart.HAND_R
            val one = f.copy(hands = listOf(h))
            val raw = JointAngles.compute(part, one)
            val ch = JointAngles.channels(part, raw)
            val cal = JointAngles.channels(part, edu.itu.softsensors.highthree.vision.HandCalibration.apply(raw, c.hub.calibFor(part)!!))
            "${part.name}${if (h.imageMirrored) "(mirrored img)" else ""} raw ${fmt(ch)} calibrated ${fmt(cal)} max|cal|=%.0f".format(
                cal.values.maxOfOrNull { kotlin.math.abs(it) } ?: 0f,
            )
        }
    }

    private fun fmt(m: Map<String, Float>) = if (m.isEmpty()) "none" else m.entries.joinToString(" ") { "%s=%.0f".format(it.key, it.value) }

    /** Plausible pose + right hand built from the ghost templates, used if the test images give no detection. */
    private fun syntheticFrame(): TrackingFrame {
        val pose = MutableList(33) { Lm(0.5f, 0.5f, 0f, 0f) }
        val pts = mapOf(
            11 to (0.6f to 0.3f), 12 to (0.4f to 0.3f), 13 to (0.68f to 0.45f), 14 to (0.32f to 0.45f),
            15 to (0.7f to 0.58f), 16 to (0.3f to 0.58f), 19 to (0.71f to 0.62f), 20 to (0.29f to 0.62f),
            23 to (0.57f to 0.6f), 24 to (0.43f to 0.6f), 25 to (0.58f to 0.75f), 26 to (0.42f to 0.75f),
            27 to (0.58f to 0.9f), 28 to (0.42f to 0.9f), 31 to (0.6f to 0.95f), 32 to (0.4f to 0.95f),
        )
        for ((i, xy) in pts) pose[i] = Lm(xy.first, xy.second, 0f, 0.99f)
        val g = Ghosts.hand(mapOf("index" to 40f), Side.RIGHT)
        val hand = g.points.map { Lm(0.2f + it.x * 0.3f, 0.1f + it.y * 0.3f, 0f) }
        return TrackingFrame(
            pose = pose, poseWorld = pose,
            hands = listOf(HandResult(Side.RIGHT, 0.99f, hand, hand)),
            imageWidth = 480, imageHeight = 640,
        )
    }

    companion object {
        const val TAG = "HT"
        val running = java.util.concurrent.atomic.AtomicBoolean(false)
        const val LIVE_MS = 8000L
        const val MODE_MS = 3000L
        const val MODE_SETTLE_MS = 700L
        const val FPS_TARGET = 25f
    }
}
