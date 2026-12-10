package edu.itu.softsensors.highthree.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edu.itu.softsensors.highthree.LocalContainer
import edu.itu.softsensors.highthree.data.AngleSeries
import edu.itu.softsensors.highthree.data.SessionKind
import edu.itu.softsensors.highthree.ui.LocalLang
import edu.itu.softsensors.highthree.ui.LocalStrings
import edu.itu.softsensors.highthree.ui.components.AngleChart
import edu.itu.softsensors.highthree.ui.components.BackBar
import edu.itu.softsensors.highthree.ui.components.CameraView
import edu.itu.softsensors.highthree.ui.components.ChartMark
import edu.itu.softsensors.highthree.ui.components.Eyebrow
import edu.itu.softsensors.highthree.ui.components.HtCard
import edu.itu.softsensors.highthree.ui.components.PrimaryButton
import edu.itu.softsensors.highthree.ui.components.SecondaryButton
import edu.itu.softsensors.highthree.ui.components.StatusDot
import edu.itu.softsensors.highthree.ui.components.TabHeader
import edu.itu.softsensors.highthree.ui.components.fmtClock
import edu.itu.softsensors.highthree.ui.theme.Accent
import edu.itu.softsensors.highthree.ui.theme.Ok
import edu.itu.softsensors.highthree.vision.BodyPart
import kotlinx.coroutines.delay

@Composable
fun SessionsScreen(onSession: (String) -> Unit) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val lang = LocalLang.current
    val data by c.store.data.collectAsStateWithLifecycle()
    val list = data.sessions.sortedByDescending { it.startTime }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TabHeader(s.sessions)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (list.isEmpty()) {
                HtCard {
                    Text("No sessions yet", style = MaterialTheme.typography.titleLarge)
                    Text("Use Track › Guided calibration or Record, then save for a patient.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else HtCard {
                list.forEachIndexed { i, ss ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ShortcutRow(sessionTitle(ss, lang), fmtDate(ss.startTime) + " · " + fmtClock(ss.durationMs)) { onSession(ss.id) }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Session detail / Saved session (PDF frame 36): owner, part, captures, chart, event timeline. */
@Composable
fun SessionDetailScreen(id: String, saved: Boolean, onBack: () -> Unit, onPatient: (String) -> Unit) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val lang = LocalLang.current
    val data by c.store.data.collectAsStateWithLifecycle()
    val ss = data.sessions.firstOrNull { it.id == id }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack, if (saved) s.savedSession else "Session")
        if (ss == null) {
            Text("Session not found", modifier = Modifier.padding(20.dp)); return@Column
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            HtCard(onClick = { onPatient(ss.patientId) }) {
                Eyebrow(when (ss.kind) { SessionKind.CALIBRATION -> "Calibration"; SessionKind.SQUAT_SENSOR -> s.squatSession; else -> "Recording" })
                Text(ss.patientId, style = MaterialTheme.typography.headlineMedium)
                Text(
                    "${if (lang == edu.itu.softsensors.highthree.data.Lang.TR) ss.bodyPart.labelTr else ss.bodyPart.label} · ${fmtDate(ss.startTime)} · ${fmtClock(ss.durationMs)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (ss.kind == SessionKind.SQUAT_SENSOR) {
                    Text(s.legSleeve, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Text("${ss.passed} of ${ss.total} sensors calibrated", style = MaterialTheme.typography.titleLarge, color = if (ss.passed == ss.total) Ok else Accent)
                }
                if (ss.kind == SessionKind.CALIBRATION) {
                    Spacer(Modifier.height(6.dp))
                    Text("${ss.passed} of ${ss.total} passed", style = MaterialTheme.typography.titleLarge, color = if (ss.passed == ss.total) Ok else Accent)
                }
            }
            if (ss.captures.isNotEmpty()) HtCard {
                Eyebrow("Channels")
                ss.captures.forEach { cap ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (cap.passed) "✓" else "✕", color = if (cap.passed) Ok else MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                        Column(Modifier.weight(1f)) {
                            Text(cap.label.replaceFirstChar { it.uppercase() } + if (cap.retried) "  (retry passed)" else "", style = MaterialTheme.typography.bodyLarge)
                            Text(cap.values.entries.joinToString("  ") { "%s %.0f°".format(it.key, it.value) }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (ss.kind == SessionKind.SQUAT_SENSOR) {
                                val sc = ss.sensorCalibration
                                val j = cap.id
                                if (sc["${j}_stand_pf"] != null) Text(
                                    "stand %.0f pF · squat %.0f pF".format(sc.getValue("${j}_stand_pf"), sc.getValue("${j}_squat_pf") ),
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (cap.romMin != null && cap.romMax != null) Text("%.0f–%.0f°".format(cap.romMin, cap.romMax), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            ss.series?.let { series ->
                HtCard {
                    Eyebrow("Angle chart")
                    Spacer(Modifier.height(6.dp))
                    val ids = series.values.keys.toList().let { k -> if (ss.bodyPart.isHand && ss.kind == SessionKind.RECORDING) k.filter { it.endsWith("_pip") }.ifEmpty { k } else k }
                    AngleChart(
                        series, ids = ids, labels = ids.associateWith { labelFor(ss, it) },
                        marks = ss.events.filter { it.type == "WARNING" }.map { ChartMark(it.tMs, "warning") } +
                            ss.events.filter { it.type == "RETRY_PASSED" }.map { ChartMark(it.tMs, "retry", Ok) },
                    )
                }
            }
            HtCard {
                Eyebrow("Timeline")
                ss.events.forEach { e ->
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtClock(e.tMs), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(56.dp))
                        StatusDot(ok = e.type == "RETRY_PASSED" || e.type == "SAVED" || e.type == "DONE", warn = e.type == "WARNING" || e.type == "SKIPPED")
                        Spacer(Modifier.width(8.dp))
                        Text(e.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Free recording of the selected part's angles (start/stop, live chart) -> saved as a session. */
@Composable
fun RecordScreen(onBack: () -> Unit, onStopped: () -> Unit) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val lang = LocalLang.current
    val recording by c.recording.collectAsStateWithLifecycle()
    val angles by c.hub.angles.collectAsStateWithLifecycle()
    var tail by remember { mutableStateOf(AngleSeries()) }
    var elapsed by remember { mutableStateOf(0L) }
    LaunchedEffect(recording) {
        while (recording) {
            tail = c.recorder.tail(10_000)
            elapsed = tail.tMs.lastOrNull() ?: 0L
            delay(200)
        }
    }
    val part = if (recording) c.recordPart else angles.part
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar({ if (recording) c.stopRecording(keep = false); onBack() }, s.record) {
            if (recording) Text("● " + fmtClock(elapsed), color = Color(0xFFE53935), style = MaterialTheme.typography.titleMedium)
        }
        CameraView(Modifier.fillMaxWidth().aspectRatio(4f / 3f))
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(ok = angles.inView, warn = !angles.inView)
                Spacer(Modifier.width(8.dp))
                Text(
                    (part?.let { if (lang == edu.itu.softsensors.highthree.data.Lang.TR) it.labelTr else it.label } ?: "Nothing in view") +
                        if (angles.inView) " · ${s.tracking}" else " · ${s.notInView}",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            HtCard {
                Eyebrow("Live angles · last 10 s")
                val p = part
                val ids = when {
                    p == null -> emptyList()
                    p.isHand -> p.joints.filter { it.id.endsWith("_pip") || it.id == "thumb_mcp" }.map { it.id }
                    else -> p.joints.map { it.id }
                }
                AngleChart(tail, ids = ids, labels = p?.joints?.associate { it.id to it.label } ?: emptyMap(), height = 160)
            }
            if (!recording) {
                PrimaryButton("● " + s.record, { angles.part?.let { c.startRecording(it) } }, enabled = angles.part != null && angles.part != BodyPart.AUTO)
                Text(
                    "Records every joint angle of the measured part. Stop, then choose the patient to save it.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                PrimaryButton("■ " + s.stop, { c.stopRecording(keep = true); onStopped() })
                SecondaryButton("Discard", { c.stopRecording(keep = false) })
            }
        }
    }
}
