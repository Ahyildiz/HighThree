package edu.itu.softsensors.highthree.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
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
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edu.itu.softsensors.highthree.LocalContainer
import edu.itu.softsensors.highthree.ui.LocalLang
import edu.itu.softsensors.highthree.ui.LocalStrings
import edu.itu.softsensors.highthree.ui.components.AngleCard
import edu.itu.softsensors.highthree.ui.components.CameraView
import edu.itu.softsensors.highthree.ui.components.Eyebrow
import edu.itu.softsensors.highthree.ui.components.HtCard
import edu.itu.softsensors.highthree.ui.components.PrimaryButton
import edu.itu.softsensors.highthree.ui.components.SecondaryButton
import edu.itu.softsensors.highthree.ui.components.StatusDot
import edu.itu.softsensors.highthree.ui.components.TabHeader
import edu.itu.softsensors.highthree.ui.theme.Accent
import edu.itu.softsensors.highthree.vision.AngleSnapshot
import edu.itu.softsensors.highthree.vision.BodyPart

@Composable
fun TrackScreen(onGuided: () -> Unit, onRecord: () -> Unit, onWearableDemo: () -> Unit = {}) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val granted by c.cameraGranted.collectAsStateWithLifecycle()
    if (!granted) {
        val sel by c.settings.state.collectAsStateWithLifecycle()
        CameraAccessContent(sel.selectedPart)
        return
    }
    val settings by c.settings.state.collectAsStateWithLifecycle()
    // lab joint log runs only while this screen is shown
    androidx.compose.runtime.DisposableEffect(Unit) {
        c.jointLog.trackOpen = true
        onDispose { c.jointLog.trackOpen = false }
    }
    val frame by c.engine.frames.collectAsStateWithLifecycle()
    val angles by c.hub.angles.collectAsStateWithLifecycle()
    val lang = LocalLang.current
    var allJoints by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TabHeader(s.track)
        CameraView(Modifier.fillMaxWidth().aspectRatio(3f / 4f))
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // live state line
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(ok = angles.inView, warn = frame.running && !angles.inView)
                Spacer(Modifier.width(8.dp))
                val partName = angles.part?.let { s.part(it, lang) } ?: "—"
                Text(
                    "$partName · " + when {
                        !frame.running -> s.cameraOff
                        angles.inView -> s.tracking
                        else -> s.notInView
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "%.0f fps · pose %.0f ms · hand %.0f ms".format(frame.fps, frame.poseMs, frame.handMs),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Field fallback: one tap flips the persisted left/right override
            Text(
                s.swapHands + if (settings.swapHands) " · " + s.swapOn else "",
                color = Accent, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .clickable { c.settings.update { it.copy(swapHands = !it.swapHands) } }.padding(vertical = 4.dp),
            )
            frame.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            BodyPartDropdown(settings.selectedPart, s.bodyPart, { s.part(it, lang) }) { p ->
                c.settings.update { it.copy(selectedPart = p) }
            }
            if (settings.selectedPart.isLeg || angles.part?.isLeg == true) {
                // legs link to the recorded textile-sensor squat
                Text(
                    s.seeTextile + " ›", color = Accent, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).clickable(onClick = onWearableDemo).padding(vertical = 6.dp),
                )
            }
            if (angles.part?.isHand == true) {
                val hp = angles.part!!
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("All ${hp.joints.size} finger joints", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = allJoints, onCheckedChange = { allJoints = it }, colors = SwitchDefaults.colors(checkedTrackColor = Accent))
                }
                // neutral zero: hold the hand open and straight, then tap
                val hasZero = settings.handZero[hp.name]?.isNotEmpty() == true
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    SecondaryButton(s.zero + " · " + s.part(hp, lang), { c.hub.zeroNow() }, Modifier.weight(1f), enabled = angles.inView)
                    if (hasZero) Text("✓ " + s.zeroed, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            AngleGrid(angles, allJoints)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PrimaryButton(s.guidedCalibration, onGuided, Modifier.weight(1f))
                SecondaryButton(s.record, onRecord, Modifier.weight(1f))
            }
            SecondaryButton("Reset ROM", { c.hub.resetRom() })
            Text(
                "Model: pose ${frame.poseModel.ifEmpty { "-" }} + hand · ${frame.delegate.ifEmpty { "-" }} · ${settings.camera.name.lowercase()} camera",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** Body-part picker as one full-width dropdown (replaces the 8 radio chips). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun BodyPartDropdown(selected: BodyPart, title: String, label: (BodyPart) -> String, onSelect: (BodyPart) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = label(selected), onValueChange = {}, readOnly = true, singleLine = true,
            label = { Text(title) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            BodyPart.SELECTABLE.forEach { p ->
                DropdownMenuItem(
                    text = { Text(label(p), color = if (p == selected) Accent else MaterialTheme.colorScheme.onSurface) },
                    onClick = { onSelect(p); expanded = false },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

/** Live angle cards (2 columns) with ROM bars. Hands: per-finger channels, or all 15 joints. */
@Composable
fun AngleGrid(angles: AngleSnapshot, allJoints: Boolean = false) {
    val part = angles.part
    if (part == null) {
        HtCard { Text("Nothing in view yet. Step back so the selected part is visible.", style = MaterialTheme.typography.bodyMedium) }
        return
    }
    data class Item(val label: String, val v: Float?, val min: Float?, val max: Float?, val sMin: Float, val sMax: Float)
    val items = if (part.isHand && !allJoints) {
        part.channels.map { ch ->
            val r = angles.rom[ch.id]
            Item(ch.label.replaceFirstChar { it.uppercase() }, angles.channels[ch.id], r?.min, r?.max, 0f, 120f)
        }
    } else {
        part.joints.map { j ->
            val r = angles.rom[j.id]
            val (lo, hi) = if (j.id.endsWith("ankle")) -40f to 60f else 0f to 180f
            Item(j.label, angles.values[j.id], r?.min, r?.max, lo, hi)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Eyebrow("Live angles · ${part.label}")
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { AngleCard(it.label, it.v, it.min, it.max, Modifier.weight(1f), it.sMin, it.sMax) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** "Camera access" screen (PDF frame 26): why, what to keep in view, Allow camera. */
@Composable
fun CameraAccessContent(part: BodyPart, onBack: (() -> Unit)? = null) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        c.cameraGranted.value = ok
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (onBack != null) edu.itu.softsensors.highthree.ui.components.BackBar(onBack, s.cameraAccess) else TabHeader(s.cameraAccess)
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            HtCard {
                Eyebrow("Before tracking")
                Spacer(Modifier.height(6.dp))
                Text("Keep ${if (part == BodyPart.AUTO) "the body part" else "your " + part.longName} in view", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text(
                    "High Three uses the camera to find hands, arms and legs and to measure joint angles. " +
                        "Frames are processed on the phone and are never stored or uploaded.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PrimaryButton(s.allowCamera, { launcher.launch(Manifest.permission.CAMERA) })
            Text(
                "If you denied it before, enable Camera for High Three in Android Settings › Apps.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
