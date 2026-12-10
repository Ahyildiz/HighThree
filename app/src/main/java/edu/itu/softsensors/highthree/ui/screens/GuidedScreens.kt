package edu.itu.softsensors.highthree.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edu.itu.softsensors.highthree.LocalContainer
import edu.itu.softsensors.highthree.calib.GuidedSession
import edu.itu.softsensors.highthree.calib.PoseStep
import edu.itu.softsensors.highthree.calib.ProtoState
import edu.itu.softsensors.highthree.calib.Protocols
import edu.itu.softsensors.highthree.ui.LocalLang
import edu.itu.softsensors.highthree.ui.LocalStrings
import edu.itu.softsensors.highthree.ui.components.AngleChart
import edu.itu.softsensors.highthree.ui.components.BackBar
import edu.itu.softsensors.highthree.ui.components.CameraView
import edu.itu.softsensors.highthree.ui.components.ChartMark
import edu.itu.softsensors.highthree.ui.components.Eyebrow
import edu.itu.softsensors.highthree.ui.components.HtCard
import edu.itu.softsensors.highthree.ui.components.PrimaryButton
import edu.itu.softsensors.highthree.ui.components.RadioChips
import edu.itu.softsensors.highthree.ui.components.SecondaryButton
import edu.itu.softsensors.highthree.ui.components.StepIndicator
import edu.itu.softsensors.highthree.ui.components.fmtClock
import edu.itu.softsensors.highthree.ui.overlay.GhostPose
import edu.itu.softsensors.highthree.ui.overlay.Ghosts
import edu.itu.softsensors.highthree.ui.theme.Accent
import edu.itu.softsensors.highthree.ui.theme.Ok
import edu.itu.softsensors.highthree.vision.BodyPart
import edu.itu.softsensors.highthree.vision.PartVisibility
import edu.itu.softsensors.highthree.vision.Side

private fun String.cap() = replaceFirstChar { it.uppercase() }
private val NUM = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight")

/** Ghost silhouette for a pose step, from the targets' midpoints. */
fun ghostFor(part: BodyPart, step: PoseStep): GhostPose {
    val mid = step.targets.associate { it.channelId to it.mid }
    return when {
        part.isHand -> Ghosts.hand(mid.mapValues { it.value * 3f }, part.side ?: Side.RIGHT)
        part.isArm -> Ghosts.arm(mid["shoulder"] ?: 0f, mid["elbow"] ?: 0f, part.side ?: Side.RIGHT)
        else -> Ghosts.leg(mid["hip"] ?: 0f, mid["knee"] ?: 0f, mid["ankle"] ?: 0f)
    }
}

/** Prepare (PDF frame 25): part, patient, wear / position phone / what will happen. */
@Composable
fun PrepareScreen(onBack: () -> Unit, onStart: (BodyPart) -> Unit, onChangePatient: () -> Unit) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val lang = LocalLang.current
    val settings by c.settings.state.collectAsStateWithLifecycle()
    val patient by c.lastPatient.collectAsStateWithLifecycle()
    val initial = remember {
        c.preselectPart?.let { c.preselectPart = null; return@remember it }
        val sel = settings.selectedPart
        val eff = if (sel == BodyPart.AUTO || sel == BodyPart.FULL_BODY) PartVisibility.resolveAuto(c.engine.frames.value) else sel
        eff?.takeIf { it in BodyPart.CONCRETE } ?: BodyPart.HAND_R
    }
    var part by remember { mutableStateOf(initial) }
    val steps = Protocols.forPart(part)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack, s.prepare)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            HtCard {
                Eyebrow("Body part")
                Spacer(Modifier.height(8.dp))
                RadioChips(BodyPart.CONCRETE, part, { s.part(it, lang) }, { part = it })
            }
            HtCard(onClick = onChangePatient) {
                Eyebrow("Patient")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(patient ?: "No patient selected", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    Text(s.changePatient + " ›", color = Accent, style = MaterialTheme.typography.labelLarge)
                }
                Text("You can also choose the patient when saving.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PrepStep(1, "Wear", if (part.isHand) "Put the glove on the ${part.longName} if you are calibrating it (optional for camera-only tracking)." else "Wear fitted clothes so the ${part.longName} outline is visible.")
            PrepStep(2, "Position phone", positionHint(part))
            PrepStep(3, "Follow five poses", "Hold each pose still for 1.5 s — capture is automatic. If one ${if (part.isHand) "finger" else "joint"} moves, only that one is repeated.")
            HtCard {
                Eyebrow("Poses")
                steps.forEachIndexed { i, st ->
                    Text("${i + 1}  ${st.name}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp))
                }
            }
            PrimaryButton(s.start, { onStart(part) })
            Spacer(Modifier.height(12.dp))
        }
    }
}

private fun positionHint(p: BodyPart) = when {
    p.isHand -> "Place the phone on a stand ~40 cm away so the wrist and all five fingertips are visible."
    p.isArm -> "Place the phone ~1.5 m away at chest height; shoulder, elbow, wrist and hip must be visible."
    else -> "Place the phone ~2 m away at hip height, side-on; hip, knee, ankle and toes must be visible."
}

@Composable
private fun PrepStep(n: Int, title: String, text: String) {
    HtCard {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface), contentAlignment = Alignment.Center) {
                Text("$n", color = MaterialTheme.colorScheme.surface, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Pose N/5 (PDF frames 27–31, 34): camera + ghost + cue + step indicator + hold ring. */
@Composable
fun PoseScreen(g: GuidedSession, onBack: () -> Unit, onWarning: () -> Unit, onDone: () -> Unit) {
    val c = LocalContainer.current
    val state by g.state.collectAsStateWithLifecycle()
    val angles by c.hub.angles.collectAsStateWithLifecycle()
    LaunchedEffect(state) {
        when (state) {
            is ProtoState.Warning -> onWarning()
            is ProtoState.Done -> onDone()
            else -> Unit
        }
    }
    val cap = state as? ProtoState.Capturing
    val idx = cap?.stepIndex ?: 0
    val step = g.protocol.step(idx)
    val total = g.protocol.steps.size
    val retry = cap?.retryChannel

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack) {
            Text("${idx + 1} / $total", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                if (retry != null) "Retry ${g.protocol.label(retry)} only" else step.name,
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(Modifier.height(8.dp))
            StepIndicator(idx + 1, total)
            Spacer(Modifier.height(10.dp))
        }
        CameraView(Modifier.fillMaxWidth().aspectRatio(3f / 4f), ghost = ghostFor(g.part, step)) {
            if (cap != null && (!cap.inView || !angles.inView)) {
                Surface(
                    color = Color(0xCC000000), shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.align(Alignment.TopCenter).padding(12.dp),
                ) {
                    Text("Keep your ${g.part.longName} in view", color = Color.White, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(14.dp).size(84.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(84.dp).clip(CircleShape).background(Color(0x99000000)))
                CircularProgressIndicator(
                    progress = { cap?.holdProgress ?: 0f }, modifier = Modifier.size(76.dp),
                    color = Accent, trackColor = Color(0x44FFFFFF), strokeWidth = 7.dp,
                )
                Text("%.0f%%".format((cap?.holdProgress ?: 0f) * 100), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val kept = cap?.keptChannels ?: emptyList()
            Text(
                if (retry != null) "${step.cue} and hold still — ${NUM.getOrElse(kept.size) { "${kept.size}" }} readings kept."
                else "${step.cue}. Hold still — capture is automatic.",
                style = MaterialTheme.typography.titleMedium,
            )
            // per-channel target feedback
            val targets = if (retry != null) step.targets.filter { it.channelId == retry } else step.targets
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                targets.forEach { t ->
                    val ok = cap?.inRange?.get(t.channelId) == true
                    val v = angles.channels[t.channelId]
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (ok) Ok.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(g.protocol.label(t.channelId).cap(), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            Text(v?.let { "%.0f°".format(it) } ?: "—", style = MaterialTheme.typography.titleMedium, color = if (ok) Ok else MaterialTheme.colorScheme.onSurface)
                            Text("%.0f–%.0f".format(t.min, t.max), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Text("Elapsed ${fmtClock(g.relNow())}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun keptText(g: GuidedSession, kept: Int) = if (g.part.isHand) "Other ${NUM.getOrElse(kept) { "$kept" }} saved." else "Other joints saved."

/** Named warning (PDF frame 32): body part, cause, retained work, next action. */
@Composable
fun WarningScreen(g: GuidedSession, onBack: () -> Unit, onInspect: () -> Unit, onRetry: () -> Unit, onSkip: () -> Unit) {
    val s = LocalStrings.current
    val w = g.state.collectAsStateWithLifecycle().value as? ProtoState.Warning ?: return
    val ch = g.protocol.label(w.failedChannel)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack) {
            Text("${w.stepIndex + 1} / ${g.protocol.steps.size}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
                Text("!", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black)
            }
            Text(w.title, style = MaterialTheme.typography.headlineMedium)
            Text(
                "${if (g.part.isHand) "${ch.cap()} finger" else ch.cap()} ${w.reason} — pose ${w.stepIndex + 1}, ${g.protocol.step(w.stepIndex).name}. ${keptText(g, w.keptChannels.size)}",
                style = MaterialTheme.typography.bodyLarge,
            )
            HtCard {
                Eyebrow("Event")
                Text("${fmtClock(w.atMs)}  ${ch.cap()} reading", style = MaterialTheme.typography.titleMedium)
                Text("Kept: " + w.keptChannels.joinToString(", ") { g.protocol.label(it) }.ifEmpty { "—" }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PrimaryButton(s.retryOnly.format(ch), onRetry)
            SecondaryButton(s.inspect, onInspect)
            TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                Text("Skip $ch for this pose (marked as failed)", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Warning detail (PDF frame 33): angle trace with the marked event time. */
@Composable
fun WarningDetailScreen(g: GuidedSession, onBack: () -> Unit, onRetry: () -> Unit) {
    val s = LocalStrings.current
    val w = g.state.collectAsStateWithLifecycle().value as? ProtoState.Warning ?: return
    val ch = g.protocol.label(w.failedChannel)
    val series = remember(w) { g.recorder.export() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack, "${ch.cap()} reading")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            HtCard {
                Eyebrow("Angle trace · ${fmtClock(w.atMs)} event")
                Spacer(Modifier.height(8.dp))
                AngleChart(
                    series, ids = g.protocol.channelIds,
                    labels = g.protocol.channelIds.associateWith { g.protocol.label(it).cap() },
                    marks = listOf(ChartMark(w.atMs, "event")), highlight = w.failedChannel, height = 200,
                )
            }
            HtCard {
                Eyebrow("What happened")
                Text("${ch.cap()} ${w.reason} while holding ${g.protocol.step(w.stepIndex).name.lowercase()}.", style = MaterialTheme.typography.bodyLarge)
                val t = g.protocol.step(w.stepIndex).targets.firstOrNull { it.channelId == w.failedChannel }
                if (t != null) Text("Target %.0f–%.0f°".format(t.min, t.max), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HtCard {
                Eyebrow(if (g.part.isHand) "Other ${NUM.getOrElse(w.keptChannels.size) { "" }} passed" else "Other joints passed")
                w.keptChannels.forEach { Text("✓  ${g.protocol.label(it).cap()}", color = Ok, style = MaterialTheme.typography.bodyLarge) }
            }
            PrimaryButton(s.retryOnly.format(ch), onRetry)
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Results (PDF frame 35): "N of M passed", per-channel status, patient + Change patient, Save. */
@Composable
fun ResultsScreen(g: GuidedSession, onBack: () -> Unit, onChangePatient: () -> Unit, onSave: () -> Unit, onRedo: () -> Unit) {
    val s = LocalStrings.current
    val lang = LocalLang.current
    val c = LocalContainer.current
    val patient by c.lastPatient.collectAsStateWithLifecycle()
    val r = remember { g.protocol.result() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack, s.results)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            HtCard {
                Eyebrow(s.part(g.part, lang) + " · " + fmtClock(r.durationMs))
                Text("${r.passedCount} of ${r.total} passed", style = MaterialTheme.typography.headlineMedium, color = if (r.passedCount == r.total) Ok else Accent)
                Spacer(Modifier.height(8.dp))
                r.channels.forEach { ch ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (ch.passed) "✓" else "✕", color = if (ch.passed) Ok else MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                        Text(ch.label.cap() + if (ch.retried) "  (recovered)" else "", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text(
                            if (ch.romMin != null && ch.romMax != null) "ROM %.0f–%.0f°".format(ch.romMin, ch.romMax) else "—",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            HtCard(onClick = onChangePatient) {
                Eyebrow("Patient")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(g.patientId ?: patient ?: "Not selected", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    Text(s.changePatient + " ›", color = Accent, style = MaterialTheme.typography.labelLarge)
                }
            }
            PrimaryButton(s.saveCalibration, onSave)
            SecondaryButton("Calibrate again", onRedo)
            Spacer(Modifier.height(12.dp))
        }
    }
}
