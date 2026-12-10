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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import edu.itu.softsensors.highthree.data.AngleSeries
import edu.itu.softsensors.highthree.data.MeasureChoice
import edu.itu.softsensors.highthree.data.NewSessionPlan
import edu.itu.softsensors.highthree.data.NewSessionTarget
import edu.itu.softsensors.highthree.data.SessionKind
import edu.itu.softsensors.highthree.data.SessionType
import edu.itu.softsensors.highthree.data.FreeMovement
import edu.itu.softsensors.highthree.ui.components.RadioChips
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.collectAsState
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
fun SessionsScreen(onSession: (String) -> Unit, onNewSession: () -> Unit) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val lang = LocalLang.current
    val data by c.store.data.collectAsStateWithLifecycle()
    val highlight by c.highlightSession.collectAsStateWithLifecycle()
    val list = NewSessionPlan.ordered(data.sessions, highlight)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TabHeader(s.sessions)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton("+ " + s.newSession, onNewSession, Modifier.fillMaxWidth())
            if (list.isEmpty()) {
                Text(s.noSessionsYet, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            } else HtCard {
                list.forEachIndexed { i, ss ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    val isNew = ss.id == highlight
                    Box(if (isNew) Modifier.background(Accent.copy(alpha = 0.10f), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp) else Modifier) {
                        ShortcutRow(
                            (if (isNew) "● " else "") + sessionTitle(ss, lang),
                            ss.patientId + " · " + fmtDate(ss.startTime) + " · " + fmtClock(ss.durationMs),
                        ) { onSession(ss.id) }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Sessions › "+ New session" chooser: patient + what to measure, then Start reuses the existing flows. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun NewSessionScreen(onBack: () -> Unit, onChangePatient: () -> Unit, onStart: (NewSessionTarget) -> Unit) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val lang = LocalLang.current
    val data by c.store.data.collectAsStateWithLifecycle()
    val last by c.lastPatient.collectAsStateWithLifecycle()
    val patient = NewSessionPlan.defaultPatient(last, data.patients, data.sessions)
    LaunchedEffect(patient) { if (patient != null && last != patient) c.lastPatient.value = patient }
    var choice by rememberSaveable { mutableStateOf(NewSessionPlan.defaultChoice(c.settings.state.value.selectedPart)) }
    var type by rememberSaveable { mutableStateOf(SessionType.GUIDED) }
    var freePart by rememberSaveable { mutableStateOf(c.settings.state.value.selectedPart) }
    var freeName by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    fun label(m: MeasureChoice) = if (lang == edu.itu.softsensors.highthree.data.Lang.TR) m.labelTr else m.label
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack, s.newSession)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            HtCard(onClick = onChangePatient) {
                Eyebrow(s.patient)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(patient ?: s.selectPatient, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    Text(s.changePatient + " ›", color = Accent, style = MaterialTheme.typography.labelLarge)
                }
            }
            HtCard {
                Eyebrow(s.type)
                Spacer(Modifier.height(8.dp))
                RadioChips(SessionType.entries.toList(), type, { if (lang == edu.itu.softsensors.highthree.data.Lang.TR) it.labelTr else it.label }, { type = it })
            }
            if (type == SessionType.FREE) HtCard {
                Eyebrow(s.freeMovement)
                Spacer(Modifier.height(8.dp))
                BodyPartDropdown(freePart, s.bodyPart, { s.part(it, lang) }) { freePart = it }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = freeName, onValueChange = { freeName = it.take(60) }, singleLine = true,
                    label = { Text(s.movementName) }, placeholder = { Text(s.movementHint) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else HtCard {
                Eyebrow(s.whatToMeasure)
                Spacer(Modifier.height(8.dp))
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = label(choice), onValueChange = {}, readOnly = true, singleLine = true,
                        label = { Text(s.whatToMeasure) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        NewSessionPlan.CHOICES.forEach { m ->
                            DropdownMenuItem(
                                text = { Text(label(m), color = if (m == choice) Accent else MaterialTheme.colorScheme.onSurface) },
                                onClick = { choice = m; expanded = false },
                                contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                            )
                        }
                    }
                }
            }
            PrimaryButton(
                s.start,
                { onStart(if (type == SessionType.FREE) NewSessionPlan.freeTarget(freePart, freeName) else NewSessionPlan.target(choice)) },
                Modifier.fillMaxWidth(), enabled = patient != null,
            )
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
                Eyebrow(when (ss.kind) { SessionKind.CALIBRATION -> "Calibration"; SessionKind.SQUAT_SENSOR -> s.squatSession; SessionKind.FREE_MOVEMENT -> s.freeMovement; else -> "Recording" })
                Text(ss.patientId, style = MaterialTheme.typography.headlineMedium)
                if (ss.kind == SessionKind.FREE_MOVEMENT) Text(ss.title ?: s.freeMovement, style = MaterialTheme.typography.titleLarge, color = Accent)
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
            if (ss.kind == SessionKind.FREE_MOVEMENT) {
                RomTable(ss.rom().map { (id, r) -> Triple(labelFor(ss, id), r.first, r.second) })
            } else if (ss.captures.isNotEmpty()) HtCard {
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
                    val ids = series.values.keys.toList().let { k -> if (ss.bodyPart.isHand && (ss.kind == SessionKind.RECORDING || ss.kind == SessionKind.FREE_MOVEMENT)) k.filter { it.endsWith("_pip") || it == "thumb_mcp" }.ifEmpty { k } else k }
                    AngleChart(
                        series, ids = ids, labels = ids.associateWith { labelFor(ss, it) },
                        marks = ss.events.filter { it.type == "WARNING" }.map { ChartMark(it.tMs, "warning") } +
                            ss.events.filter { it.type == "RETRY_PASSED" }.map { ChartMark(it.tMs, "retry", Ok) } +
                            ss.events.filter { it.type == "MARK" }.map { ChartMark(it.tMs, it.text, Accent) },
                    )
                }
            }
            HtCard {
                Eyebrow("Timeline")
                ss.events.forEach { e ->
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtClock(e.tMs), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(56.dp))
                        StatusDot(ok = e.type == "RETRY_PASSED" || e.type == "SAVED" || e.type == "DONE" || e.type == "STOP", warn = e.type == "WARNING" || e.type == "SKIPPED" || e.type == "MARK")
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

/** Per-joint min / max / ROM table (free-movement summary and saved session). */
@Composable
fun RomTable(rows: List<Triple<String, Float, Float>>) {
    val s = LocalStrings.current
    HtCard {
        Eyebrow(s.rangeOfMotion)
        if (rows.isEmpty()) Text("—", style = MaterialTheme.typography.bodyMedium)
        rows.forEach { (label, lo, hi) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text("%.0f–%.0f°".format(lo, hi), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Text("ROM %.0f°".format(hi - lo), style = MaterialTheme.typography.labelLarge, color = Accent)
            }
        }
    }
}

/**
 * Sessions › New session › Free movement: live camera + skeleton + angle cards for [part],
 * Start → timer, Mark, Stop → summary (duration, ROM per joint, chart) → Save for the chosen patient / Discard.
 */
@Composable
fun FreeMovementScreen(part: BodyPart, title: String, onBack: () -> Unit, onSaved: (String) -> Unit, onDiscard: () -> Unit) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val lang = LocalLang.current
    val recording by c.recording.collectAsStateWithLifecycle()
    val marks by c.recordMarks.collectAsStateWithLifecycle()
    val angles by c.hub.angles.collectAsStateWithLifecycle()
    var stopped by remember { mutableStateOf(false) }
    var elapsed by remember { mutableStateOf(0L) }
    val shownTitle = if (lang == edu.itu.softsensors.highthree.data.Lang.TR && title == FreeMovement.DEFAULT_TITLE) FreeMovement.DEFAULT_TITLE_TR else title
    androidx.compose.runtime.DisposableEffect(part) {
        c.hub.override.value = part
        onDispose { if (c.recording.value) c.discardRecording(); c.hub.override.value = null }
    }
    LaunchedEffect(recording) {
        val t0 = android.os.SystemClock.elapsedRealtime()
        while (recording) { elapsed = android.os.SystemClock.elapsedRealtime() - t0; delay(200) }
    }
    val live = angles.part?.takeIf { it != BodyPart.AUTO && angles.inView }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar({ c.discardRecording(); onBack() }, shownTitle) {
            if (recording) Text("● " + fmtClock(elapsed), color = Color(0xFFE53935), style = MaterialTheme.typography.titleMedium)
        }
        if (!stopped) {
            CameraView(Modifier.fillMaxWidth().aspectRatio(3f / 4f))
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(ok = angles.inView, warn = !angles.inView)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        (angles.part?.let { s.part(it, lang) } ?: s.part(part, lang)) + " · " + if (angles.inView) s.tracking else s.notInView,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (!recording) {
                    PrimaryButton("● " + s.start, { live?.let { c.hub.resetRom(); c.startRecording(it, maxRows = 200_000) } }, Modifier.fillMaxWidth(), enabled = live != null)
                    Text(if (live == null) s.waitForPart else s.freeHint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PrimaryButton("■ " + s.stop, { c.stopRecording(keep = true); stopped = true }, Modifier.weight(1f))
                        SecondaryButton("⚑ " + s.mark + if (marks.isNotEmpty()) " (${marks.size})" else "", { c.markRecording() }, Modifier.weight(1f))
                    }
                }
                AngleGrid(angles)
            }
        } else {
            val series = remember { c.pendingRecording ?: AngleSeries() }
            val rec = c.recordPart ?: part
            val rom = remember(series) { FreeMovement.romSummary(series) }
            val trace = remember(series) { FreeMovement.downsample(series) }
            val labels = rec.joints.associate { it.id to it.label }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HtCard {
                    Eyebrow(s.summary)
                    Text(c.lastPatient.value ?: "—", style = MaterialTheme.typography.headlineMedium)
                    Text("${s.part(rec, lang)} · ${s.duration} ${fmtClock(c.lastRecordingMs)} · ${s.marks} ${marks.size}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                RomTable(rom.map { Triple(labels[it.id] ?: it.id, it.min, it.max) })
                HtCard {
                    Eyebrow(s.angleChart)
                    Spacer(Modifier.height(6.dp))
                    val ids = trace.values.keys.toList().let { k -> if (rec.isHand) k.filter { it.endsWith("_pip") || it == "thumb_mcp" }.ifEmpty { k } else k }
                    AngleChart(trace, ids = ids, labels = labels, marks = marks.mapIndexed { i, t -> ChartMark(t, "${s.mark} ${i + 1}", Accent) })
                }
                PrimaryButton(s.save, {
                    val pid = c.lastPatient.value
                    val saved = if (pid != null) c.saveFreeMovement(pid, title) else null
                    if (saved != null) onSaved(saved.id)
                }, Modifier.fillMaxWidth(), enabled = c.lastPatient.value != null && series.tMs.isNotEmpty())
                SecondaryButton(s.discard, { c.discardRecording(); onDiscard() }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
