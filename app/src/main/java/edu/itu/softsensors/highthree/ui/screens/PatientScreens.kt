package edu.itu.softsensors.highthree.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edu.itu.softsensors.highthree.LocalContainer
import edu.itu.softsensors.highthree.data.Session
import edu.itu.softsensors.highthree.data.SessionKind
import edu.itu.softsensors.highthree.ui.LocalLang
import edu.itu.softsensors.highthree.ui.LocalStrings
import edu.itu.softsensors.highthree.ui.components.BackBar
import edu.itu.softsensors.highthree.ui.components.Eyebrow
import edu.itu.softsensors.highthree.ui.components.HtCard
import edu.itu.softsensors.highthree.ui.components.PrimaryButton
import edu.itu.softsensors.highthree.ui.components.RadioList
import edu.itu.softsensors.highthree.ui.components.RomBar
import edu.itu.softsensors.highthree.ui.components.SecondaryButton
import edu.itu.softsensors.highthree.ui.components.TabHeader
import edu.itu.softsensors.highthree.ui.theme.Accent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DATE = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.UK)
fun fmtDate(ms: Long): String = DATE.format(Date(ms))

@Composable
fun PatientsScreen(onPatient: (String) -> Unit, onAdd: () -> Unit) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val data by c.store.data.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TabHeader(s.patients)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Anonymous patient records. No names or health data are stored.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HtCard {
                data.patients.forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    val ss = data.sessions.filter { it.patientId == p.id }
                    ShortcutRow(
                        p.id + (p.initials?.let { "  ·  $it" } ?: ""),
                        if (ss.isEmpty()) "No activity yet" else "${ss.size} session${if (ss.size == 1) "" else "s"} · last ${fmtDate(ss.maxOf { it.startTime })}",
                    ) { onPatient(p.id) }
                }
            }
            PrimaryButton(s.addPatient, onAdd)
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Add-patient form (PDF frames 52–54): two-digit ID, optional initials, duplicate-ID error. */
@Composable
fun AddPatientScreen(onBack: () -> Unit, onCreated: (String) -> Unit) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    var number by remember { mutableStateOf("") }
    var initials by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Accent, focusedLabelColor = Accent, cursorColor = Accent)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack, "Add patient")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(
                value = number, onValueChange = { v -> number = v.filter(Char::isDigit).take(2); error = null },
                label = { Text("Patient number") }, prefix = { Text("P-") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = error != null, supportingText = { Text(error ?: "Two digits, e.g. 21") },
                modifier = Modifier.fillMaxWidth(), colors = colors,
            )
            OutlinedTextField(
                value = initials, onValueChange = { v -> initials = v.take(3); error = null },
                label = { Text("Initials (optional)") }, singleLine = true,
                supportingText = { Text("Up to 3 letters, e.g. AK") },
                modifier = Modifier.fillMaxWidth(), colors = colors,
            )
            PrimaryButton(s.createPatient, {
                val err = c.store.addPatient(number, initials)
                if (err != null) error = err else onCreated("P-$number")
            })
        }
    }
}

/** Patient overview (PDF frames 47–49, 56–68): latest activity, ROM per joint, sessions, comparison. */
@Composable
fun PatientOverviewScreen(id: String, onBack: () -> Unit, onSession: (String) -> Unit, onCompare: () -> Unit, onUnderDev: () -> Unit) {
    val c = LocalContainer.current
    val lang = LocalLang.current
    val s = LocalStrings.current
    val data by c.store.data.collectAsStateWithLifecycle()
    val p = data.patients.firstOrNull { it.id == id }
    val sessions = data.sessions.filter { it.patientId == id }.sortedByDescending { it.startTime }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack, id + (p?.initials?.let { " · $it" } ?: ""))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val latest = sessions.firstOrNull()
            HtCard {
                Eyebrow("Latest activity")
                if (latest == null) {
                    Text("No activity yet", style = MaterialTheme.typography.titleLarge)
                    Text("Run a guided calibration or a recording and save it for $id.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(sessionTitle(latest, lang), style = MaterialTheme.typography.titleLarge)
                    Text(fmtDate(latest.startTime), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (latest != null) {
                HtCard {
                    Eyebrow("Movement analysis · ROM per joint")
                    Spacer(Modifier.height(6.dp))
                    val rom = latest.rom()
                    if (rom.isEmpty()) Text("No angle data in this session.", style = MaterialTheme.typography.bodyMedium)
                    rom.forEach { (j, r) ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                            Text(labelFor(latest, j), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(110.dp))
                            RomBar(null, r.first, r.second, scaleMin = minOf(0f, r.first), scaleMax = maxOf(180f, r.second), modifier = Modifier.weight(1f))
                            Text("  %.0f°".format(r.second - r.first), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            HtCard {
                Eyebrow(s.sessions)
                if (sessions.isEmpty()) Text("—", style = MaterialTheme.typography.bodyMedium)
                sessions.forEachIndexed { i, ss ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ShortcutRow(sessionTitle(ss, lang), fmtDate(ss.startTime)) { onSession(ss.id) }
                }
            }
            HtCard {
                ShortcutRow(s.comparison, if (sessions.size >= 2) "Compare ROM of two sessions" else "Illustrative until two sessions exist", onCompare)
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ShortcutRow("Linked devices", "Camera tracking · no wearable linked yet", onUnderDev)
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ShortcutRow("Feedback / exercises", s.underDevelopment, onUnderDev)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

fun sessionTitle(ss: Session, lang: edu.itu.softsensors.highthree.data.Lang): String {
    val kind = when (ss.kind) {
        SessionKind.CALIBRATION -> "Calibration ${ss.passed}/${ss.total}"
        SessionKind.SQUAT_SENSOR -> if (lang == edu.itu.softsensors.highthree.data.Lang.TR) edu.itu.softsensors.highthree.ui.Strings.TR.squatSession else edu.itu.softsensors.highthree.ui.Strings.EN.squatSession
        SessionKind.RECORDING -> "Recording"
        SessionKind.FREE_MOVEMENT -> ss.title?.takeUnless { lang == edu.itu.softsensors.highthree.data.Lang.TR && it == edu.itu.softsensors.highthree.data.FreeMovement.DEFAULT_TITLE }
            ?: edu.itu.softsensors.highthree.ui.Strings.of(lang).freeMovement
    }
    val part = if (lang == edu.itu.softsensors.highthree.data.Lang.TR) ss.bodyPart.labelTr else ss.bodyPart.label
    return "${ss.patientId} · $part · $kind"
}

private val SQUAT_SERIES = mapOf("knee_sensor" to "Knee · sensor", "knee_ref" to "Knee · markers", "hip_sensor" to "Hip · sensor", "hip_ref" to "Hip · markers")

fun labelFor(ss: Session, id: String): String =
    (if (ss.kind == SessionKind.SQUAT_SENSOR) SQUAT_SERIES[id] else null)
        ?: ss.captures.firstOrNull { it.id == id }?.label?.replaceFirstChar { it.uppercase() }
        ?: ss.bodyPart.joints.firstOrNull { it.id == id }?.label
        ?: id.replaceFirstChar { it.uppercase() }

/** Earlier vs latest (PDF frames 50–51). Illustrative when fewer than two sessions of the same part exist. */
@Composable
fun ComparisonScreen(id: String, onBack: () -> Unit) {
    val c = LocalContainer.current
    val lang = LocalLang.current
    val s = LocalStrings.current
    val data by c.store.data.collectAsStateWithLifecycle()
    val sessions = data.sessions.filter { it.patientId == id }.sortedBy { it.startTime }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack, s.comparison)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val latest = sessions.lastOrNull()
            if (latest == null) {
                HtCard {
                    Text("No sessions for $id yet", style = MaterialTheme.typography.titleLarge)
                    Text("Save a calibration or recording first; the comparison appears here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                return@Column
            }
            val earlier = sessions.dropLast(1).lastOrNull { it.bodyPart == latest.bodyPart }
            val latestRom = latest.rom()
            val illustrative = earlier == null
            val earlierRom = earlier?.rom() ?: latestRom.mapValues { (_, r) -> r.first to (r.first + (r.second - r.first) * 0.8f) }
            HtCard {
                Eyebrow("$id · ${if (lang == edu.itu.softsensors.highthree.data.Lang.TR) latest.bodyPart.labelTr else latest.bodyPart.label}")
                Text(
                    if (illustrative) "Earlier: illustrative (80 % of latest) · Latest: ${fmtDate(latest.startTime)}"
                    else "Earlier: ${fmtDate(earlier!!.startTime)} · Latest: ${fmtDate(latest.startTime)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HtCard {
                Eyebrow("Range of motion")
                latestRom.forEach { (j, r) ->
                    val e = earlierRom[j]
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(labelFor(latest, j), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        val d = (r.second - r.first) - (e?.let { it.second - it.first } ?: 0f)
                        Text("%+.0f°".format(d), color = if (d >= 0) edu.itu.softsensors.highthree.ui.theme.Ok else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
                    }
                    Text("Earlier", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    RomBar(null, e?.first, e?.second, scaleMin = minOf(0f, r.first), scaleMax = maxOf(180f, r.second))
                    Text("Latest", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    RomBar(null, r.first, r.second, scaleMin = minOf(0f, r.first), scaleMax = maxOf(180f, r.second))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** "Save for which patient?" (PDF frame 55). */
@Composable
fun PatientPickerScreen(title: String, confirmLabel: (String) -> String, initial: String?, onBack: () -> Unit, onAdd: () -> Unit, onConfirm: (String) -> Unit) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val data by c.store.data.collectAsStateWithLifecycle()
    var sel by remember { mutableStateOf(initial) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackBar(onBack, title)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            HtCard {
                RadioList(data.patients, data.patients.firstOrNull { it.id == sel }, { it.id + (it.initials?.let { i -> " · $i" } ?: "") }, { sel = it.id }) { p ->
                    val n = data.sessions.count { it.patientId == p.id }
                    if (n == 0) "No sessions yet" else "$n session${if (n == 1) "" else "s"}"
                }
            }
            TextButton(onClick = onAdd, modifier = Modifier.clip(RoundedCornerShape(12.dp))) { Text(s.addPatient, color = Accent, style = MaterialTheme.typography.labelLarge) }
            PrimaryButton(sel?.let(confirmLabel) ?: "Select a patient", { sel?.let(onConfirm) }, enabled = sel != null)
            SecondaryButton(s.back, onBack)
        }
    }
}
