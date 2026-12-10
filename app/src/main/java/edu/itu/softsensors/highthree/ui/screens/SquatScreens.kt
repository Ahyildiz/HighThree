package edu.itu.softsensors.highthree.ui.screens

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edu.itu.softsensors.highthree.LocalContainer
import edu.itu.softsensors.highthree.calib.SQUAT_JOINTS
import edu.itu.softsensors.highthree.calib.SquatData
import edu.itu.softsensors.highthree.calib.SquatPose
import edu.itu.softsensors.highthree.calib.SquatState
import edu.itu.softsensors.highthree.data.AngleSeries
import edu.itu.softsensors.highthree.ui.LocalStrings
import edu.itu.softsensors.highthree.ui.Strings
import edu.itu.softsensors.highthree.ui.components.AngleChart
import edu.itu.softsensors.highthree.ui.components.BackBar
import edu.itu.softsensors.highthree.ui.components.Eyebrow
import edu.itu.softsensors.highthree.ui.components.HtCard
import edu.itu.softsensors.highthree.ui.components.PrimaryButton
import edu.itu.softsensors.highthree.ui.components.SERIES_COLORS
import edu.itu.softsensors.highthree.ui.components.SecondaryButton
import edu.itu.softsensors.highthree.ui.components.StepIndicator
import edu.itu.softsensors.highthree.ui.components.fmtClock
import edu.itu.softsensors.highthree.ui.theme.Accent
import edu.itu.softsensors.highthree.ui.theme.Ok
import kotlin.math.atan2
import kotlin.math.hypot

// ---------------------------------------------------------------- video player (MediaPlayer on a TextureView, no extra deps)
class SquatPlayer(context: Context, loop: Boolean) {
    private val mp = MediaPlayer()
    var prepared by mutableStateOf(false); private set
    var playing by mutableStateOf(false); private set
    var durationMs by mutableStateOf(0L); private set
    private var autoplay = true
    /** Wall time from create to prepared (reported by the autotest). */
    val createdNs = System.nanoTime()
    var prepareMs = -1L; private set

    init {
        context.assets.openFd("squat/squat.mp4").use { fd -> mp.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length) }
        mp.isLooping = loop
        mp.setVolume(0f, 0f)
        mp.setOnPreparedListener {
            prepared = true; durationMs = it.duration.toLong(); prepareMs = (System.nanoTime() - createdNs) / 1_000_000
            if (autoplay) play()
        }
        mp.setOnCompletionListener { playing = false }
        mp.prepareAsync()
    }

    fun position(): Long = if (prepared) mp.currentPosition.toLong() else 0L
    fun play() { if (prepared) { mp.start(); playing = true } else autoplay = true }
    fun pause() { if (prepared && mp.isPlaying) mp.pause(); playing = false; autoplay = false }
    fun toggle() = if (playing) pause() else play()
    fun seek(ms: Long) { if (prepared) mp.seekTo(ms.coerceIn(0, durationMs), MediaPlayer.SEEK_CLOSEST) }
    fun setSurface(s: Surface?) = mp.setSurface(s)
    fun release() { runCatching { mp.release() }; playing = false }
}

@Composable
fun rememberSquatPlayer(loop: Boolean = true): SquatPlayer {
    val ctx = LocalContext.current
    val p = remember { SquatPlayer(ctx.applicationContext, loop) }
    DisposableEffect(p) { onDispose { p.release() } }
    return p
}

/** Sample index at the player's position, updated every frame. */
@Composable
fun rememberPlaybackIndex(player: SquatPlayer, data: SquatData): State<Int> {
    val idx = remember { mutableIntStateOf(0) }
    LaunchedEffect(player) {
        while (true) {
            withFrameNanos { }
            val i = data.indexAt(player.position())
            if (i != idx.intValue) idx.intValue = i
        }
    }
    return idx
}

private val PT_COLORS = mapOf("Shoulder" to Color(0xFFE6194B), "Hip" to Color(0xFFF58231), "Knee" to Color(0xFF3CB44B), "Ankle" to Color(0xFF4363D8), "Toe" to Color(0xFFC03CC8))
private val CHAIN = listOf("Shoulder", "Hip", "Knee", "Ankle", "Toe")

/** Clip + marker skeleton + flexion arcs (proximal segment extended past the joint, arc to the distal segment). */
@Composable
fun SquatVideo(
    player: SquatPlayer, data: SquatData, index: Int, modifier: Modifier = Modifier,
    labels: Map<String, String> = emptyMap(), overlay: @Composable BoxScope.() -> Unit = {},
) {
    val v = data.meta.video
    Box(modifier.fillMaxWidth().height(400.dp).background(Color.Black)) {
        Box(Modifier.fillMaxHeight().aspectRatio(v.w.toFloat() / v.h).align(Alignment.Center)) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            var surface: Surface? = null
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { surface = Surface(st); player.setSurface(surface) }
                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { player.setSurface(null); surface?.release(); return true }
                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            Canvas(Modifier.fillMaxSize()) { drawSkeleton(data, index, labels) }
        }
        overlay()
    }
}

private fun DrawScope.drawSkeleton(d: SquatData, i: Int, labels: Map<String, String>) {
    fun p(name: String): Offset? {
        val pt = d.pts[name] ?: return null
        val x = pt.x.getOrNull(i) ?: return null; val y = pt.y.getOrNull(i) ?: return null
        return Offset(x * size.width, y * size.height)
    }
    val pts = CHAIN.associateWith { p(it) }
    val w = 2.5.dp.toPx()
    for (k in 0 until CHAIN.size - 1) {
        val a = pts[CHAIN[k]]; val b = pts[CHAIN[k + 1]]
        if (a != null && b != null) drawLine(Color.White, a, b, strokeWidth = w)
    }
    // flexion arcs: hip (shoulder-hip-knee) and knee (hip-knee-ankle)
    for ((joint, tri) in listOf("hip" to Triple("Shoulder", "Hip", "Knee"), "knee" to Triple("Hip", "Knee", "Ankle"))) {
        val a = pts[tri.first] ?: continue; val j = pts[tri.second] ?: continue; val b = pts[tri.third] ?: continue
        val ext = j - a; val dist = b - j
        val le = hypot(ext.x, ext.y); val ld = hypot(dist.x, dist.y)
        if (le < 1f || ld < 1f) continue
        val r = minOf(ld, le) * 0.45f
        val col = if (joint == "knee") Color(0xFF3CB44B) else Color(0xFFF58231)
        drawLine(col.copy(alpha = 0.8f), j, j + ext / le * r * 1.4f, strokeWidth = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
        val a0 = Math.toDegrees(atan2(ext.y, ext.x).toDouble()).toFloat()
        val a1 = Math.toDegrees(atan2(dist.y, dist.x).toDouble()).toFloat()
        var sweep = a1 - a0
        while (sweep > 180f) sweep -= 360f
        while (sweep < -180f) sweep += 360f
        drawArc(col, a0, sweep, useCenter = false, topLeft = Offset(j.x - r, j.y - r), size = Size(2 * r, 2 * r), style = Stroke(width = 3.dp.toPx()))
        labels[joint]?.let { txt ->
            val mid = Math.toRadians((a0 + sweep / 2).toDouble())
            val lx = j.x + (r + 14.dp.toPx()) * kotlin.math.cos(mid).toFloat()
            val ly = j.y + (r + 14.dp.toPx()) * kotlin.math.sin(mid).toFloat()
            val paint = android.graphics.Paint().apply { color = android.graphics.Color.WHITE; textSize = 13.sp.toPx(); isAntiAlias = true; isFakeBoldText = true; setShadowLayer(4f, 0f, 0f, android.graphics.Color.BLACK) }
            drawContext.canvas.nativeCanvas.drawText(txt, lx - paint.measureText(txt) / 2, ly + paint.textSize / 3, paint)
        }
    }
    for (n in CHAIN) pts[n]?.let { drawCircle(PT_COLORS.getValue(n), 5.dp.toPx(), it); drawCircle(Color.White, 5.dp.toPx(), it, style = Stroke(1.5.dp.toPx())) }
}

private fun Strings.jointLabel(j: String) = if (j == "knee") knee else hip
private fun Strings.sensorLabel(j: String) = if (j == "knee") kneeSensor else hipSensor
private fun Strings.poseLabel(p: SquatPose) = if (p == SquatPose.STAND) standUpright else deepSquat

// ---------------------------------------------------------------- 1. intro
@Composable
fun SquatIntroScreen(onBack: () -> Unit, onStart: () -> Unit) {
    val s = LocalStrings.current
    val c = LocalContainer.current
    val meta = remember { c.squat.data.meta }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack, s.wearableDemoTitle)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(s.squatIntro, style = MaterialTheme.typography.bodyLarge)
            HtCard {
                Eyebrow("Device")
                Text(s.legSleeve, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(6.dp))
                Text("${s.kneeSensor} · ${s.hipSensor} · pF", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${meta.participant} · ${"%.0f".format(meta.video.frames / meta.video.fps)} s · 6 squats · face blurred", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Sensor ↔ video aligned as in the paper: r knee %.2f, hip %.2f".format(meta.alignment.rKnee, meta.alignment.rHip), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HtCard {
                Eyebrow("Steps")
                listOf("1  ${s.standUpright}", "2  ${s.deepSquat}", "3  Replay: ${s.sensorCalibrated} vs ${s.cameraMp} vs ${s.referenceMarkers}").forEach {
                    Text(it, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp))
                }
                Text("Each pose is captured automatically when both sensors are steady for 1.5 s inside it.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
            PrimaryButton(s.start, onStart)
            Spacer(Modifier.height(12.dp))
        }
    }
}

// ---------------------------------------------------------------- 2. calibrate (two poses)
@Composable
fun SquatCalibrateScreen(onBack: () -> Unit, onWarning: () -> Unit, onDone: () -> Unit) {
    val s = LocalStrings.current
    val c = LocalContainer.current
    val demo = c.squat
    val data = demo.data
    val state by demo.state.collectAsStateWithLifecycle()
    val player = rememberSquatPlayer(loop = true)
    val index by rememberPlaybackIndex(player, data)
    // feed every sample the player passed (catch-up), restart on loop
    val lastFed = remember { mutableIntStateOf(-1) }
    LaunchedEffect(index) {
        if (demo.state.value !is SquatState.Capturing) return@LaunchedEffect
        if (index < lastFed.intValue) lastFed.intValue = index - 1
        for (i in (lastFed.intValue + 1)..index) {
            val st = demo.feed(i)
            if (st !is SquatState.Capturing) break
        }
        lastFed.intValue = index
    }
    LaunchedEffect(state) {
        when (state) {
            is SquatState.Warning -> { player.pause(); onWarning() }
            is SquatState.Done -> { player.pause(); onDone() }
            else -> Unit
        }
    }
    val cap = state as? SquatState.Capturing
    val pose = cap?.pose ?: SquatPose.STAND
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack) { Text("${pose.ordinal + 1} / 2", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(if (cap?.retry == true) s.retrySquat else s.poseLabel(pose), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp)); StepIndicator(pose.ordinal + 1, 2); Spacer(Modifier.height(10.dp))
        }
        SquatVideo(player, data, index, labels = SQUAT_JOINTS.associateWith { j -> data.ref(j, index)?.let { "%.0f°".format(it) } ?: "" }) {
            if (cap != null && !cap.inPose) {
                Surface(color = Color(0xCC000000), shape = RoundedCornerShape(14.dp), modifier = Modifier.align(Alignment.TopCenter).padding(12.dp)) {
                    Text("Waiting for: ${s.poseLabel(pose).lowercase()}", color = Color.White, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(14.dp).size(84.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(84.dp).clip(CircleShape).background(Color(0x99000000)))
                CircularProgressIndicator(progress = { cap?.holdProgress ?: 0f }, modifier = Modifier.size(76.dp), color = Accent, trackColor = Color(0x44FFFFFF), strokeWidth = 7.dp)
                Text("%.0f%%".format((cap?.holdProgress ?: 0f) * 100), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                if (pose == SquatPose.STAND) "Stand still with straight legs. Capture is automatic when both sensors are steady for 1.5 s."
                else "Go down into a deep squat and hold. Capture is automatic when both sensors are steady for 1.5 s.",
                style = MaterialTheme.typography.titleMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SQUAT_JOINTS.forEach { j ->
                    val steady = cap?.steadiness?.get(j) ?: 0f
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.weight(1f)) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(progress = { steady }, modifier = Modifier.size(46.dp), color = if (steady > 0.5f) Ok else Accent, trackColor = MaterialTheme.colorScheme.surfaceVariant, strokeWidth = 5.dp)
                                Text("%.0f".format(steady * 100), style = MaterialTheme.typography.labelSmall)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(s.sensorLabel(j), style = MaterialTheme.typography.labelLarge)
                                Text(data.pf(j, index)?.let { "%.0f pF".format(it) } ?: "—", style = MaterialTheme.typography.titleLarge)
                                Text("camera " + (data.ref(j, index)?.let { "%.0f°".format(it) } ?: "—"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Text("Ring = ${s.steady} (pF range over the last 1.5 s vs the allowed range)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            demo.calibrator?.stand?.let { st ->
                HtCard {
                    Eyebrow(s.captured)
                    Text("✓  ${s.standUpright}: " + SQUAT_JOINTS.joinToString(" · ") { j -> "%s %.0f pF = %.0f°".format(s.jointLabel(j), st.pf.getValue(j), st.deg.getValue(j)) }, color = Ok, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Text("Elapsed ${fmtClock(demo.elapsed())} · clip ${"%.1f".format(index / data.meta.video.fps)} s", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------- warning (implausible span)
@Composable
fun SquatWarningScreen(onBack: () -> Unit, onRetry: () -> Unit, onStartOver: () -> Unit) {
    val s = LocalStrings.current
    val c = LocalContainer.current
    val w = c.squat.state.collectAsStateWithLifecycle().value as? SquatState.Warning ?: return
    val names = w.bad.joinToString(" and ") { s.sensorLabel(it.joint).lowercase() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack) { Text("2 / 2", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                Text("!", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black)
            }
            Text("Check the $names", style = MaterialTheme.typography.headlineMedium)
            Text(
                "The squat − stand difference is only " + w.bad.joinToString(", ") { "%.0f%%".format(it.fraction * 100) } +
                    " of what this sleeve usually shows (at least 50% expected). The stand reading was kept.",
                style = MaterialTheme.typography.bodyLarge,
            )
            HtCard {
                Eyebrow("Event · ${fmtClock(w.atMs)}")
                w.checks.forEach { k ->
                    Text(
                        "${if (k.plausible) "✓" else "✕"}  ${s.sensorLabel(k.joint)}: %.0f → %.0f pF (span %.0f of %.0f pF expected)".format(
                            w.stand.pf.getValue(k.joint), w.squat.pf.getValue(k.joint), k.spanPf, k.expectedPf),
                        color = if (k.plausible) Ok else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            PrimaryButton(s.retrySquat, onRetry)
            SecondaryButton(s.startOver, onStartOver)
        }
    }
}

// ---------------------------------------------------------------- 3. live / replay
@Composable
fun SquatLiveScreen(onBack: () -> Unit, onSave: () -> Unit, onAgain: () -> Unit) {
    val s = LocalStrings.current
    val c = LocalContainer.current
    val demo = c.squat
    val data = demo.data
    val cal = demo.cal ?: run { LaunchedEffect(Unit) { onBack() }; return }
    val fits = remember(cal) { demo.fits(cal) }
    val player = rememberSquatPlayer(loop = true)
    val index by rememberPlaybackIndex(player, data)
    val scrub: MutableState<Float?> = remember { mutableStateOf(null) }
    val shownIndex = scrub.value?.let { (it * (data.n - 1)).toInt() } ?: index
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack, s.wearableDemoTitle)
        SquatVideo(player, data, shownIndex, labels = SQUAT_JOINTS.associateWith { j -> data.pf(j, shownIndex)?.let { "%.0f°".format(cal.getValue(j).degrees(it)) } ?: "" })
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SecondaryButton(if (player.playing) "❚❚ " + s.pause else "▶ " + s.play, { player.toggle() }, Modifier.width(132.dp))
                Spacer(Modifier.width(12.dp))
                Slider(
                    value = scrub.value ?: (shownIndex.toFloat() / (data.n - 1)),
                    onValueChange = { scrub.value = it; player.seek((it * data.n / data.meta.video.fps * 1000).toLong()) },
                    onValueChangeFinished = { scrub.value = null },
                    colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),
                    modifier = Modifier.weight(1f),
                )
            }
            Text("%.1f s / %.1f s · %s".format(shownIndex / data.meta.video.fps, data.n / data.meta.video.fps, data.meta.participant), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SQUAT_JOINTS.forEach { j -> JointCompareCard(j, data, shownIndex, cal.getValue(j)::degrees, fits.sensor.getValue(j), fits.camera.getValue(j)) }
            HtCard {
                Eyebrow("Calibration")
                val st = demo.calibrator?.stand; val sq = demo.calibrator?.squat
                if (st != null && sq != null) SQUAT_JOINTS.forEach { j ->
                    Text("%s: %.0f pF → %.0f° · %.0f pF → %.0f°".format(s.sensorLabel(j), st.pf.getValue(j), st.deg.getValue(j), sq.pf.getValue(j), sq.deg.getValue(j)), style = MaterialTheme.typography.bodyMedium)
                }
                Text("Two-point linear map per sensor, clamped −10…anatomical deep squat + 15°.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PrimaryButton(s.saveSession, onSave)
            SecondaryButton("Calibrate again", onAgain)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun JointCompareCard(j: String, d: SquatData, i: Int, toDeg: (Float) -> Float, sensorFit: edu.itu.softsensors.highthree.calib.FitStats, camFit: edu.itu.softsensors.highthree.calib.FitStats) {
    val s = LocalStrings.current
    val sensor = d.pf(j, i)?.let(toDeg); val cam = d.mp(j, i); val ref = d.ref(j, i)
    HtCard {
        Eyebrow(s.jointLabel(j) + " flexion")
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            listOf(Triple(s.sensorCalibrated, sensor, SERIES_COLORS[0]), Triple(s.cameraMp, cam, SERIES_COLORS[1]), Triple(s.referenceMarkers, ref, SERIES_COLORS[2])).forEach { (lbl, v, col) ->
                Column(Modifier.weight(1f)) {
                    Text(lbl, style = MaterialTheme.typography.labelSmall, color = col, maxLines = 2)
                    Text(v?.let { "%.0f°".format(it) } ?: "—", style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
        // scrolling chart: last 6 s
        val from = (i - (6 * d.meta.video.fps).toInt()).coerceAtLeast(0)
        val idx = (from..i step 2).toList().ifEmpty { listOf(i) }
        val series = AngleSeries(
            tMs = idx.map { d.tMs(it) },
            values = linkedMapOf("sensor" to idx.map { k -> d.pf(j, k)?.let(toDeg) }, "camera" to idx.map { d.mp(j, it) }, "ref" to idx.map { d.ref(j, it) }),
        )
        Spacer(Modifier.height(6.dp))
        AngleChart(series, ids = listOf("sensor", "camera", "ref"), labels = mapOf("sensor" to s.sensorCalibrated, "camera" to s.cameraMp, "ref" to s.referenceMarkers), height = 130)
        Text(
            "Whole clip vs markers — sensor: r %.2f · MAE %.0f° | camera: r %.2f · MAE %.0f°".format(sensorFit.r, sensorFit.mae, camFit.r, camFit.mae),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
        )
    }
}
