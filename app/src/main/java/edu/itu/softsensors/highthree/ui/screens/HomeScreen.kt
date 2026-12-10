package edu.itu.softsensors.highthree.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edu.itu.softsensors.highthree.LocalContainer
import edu.itu.softsensors.highthree.ui.LocalLang
import edu.itu.softsensors.highthree.ui.LocalStrings
import edu.itu.softsensors.highthree.ui.components.Eyebrow
import edu.itu.softsensors.highthree.ui.components.HtCard
import edu.itu.softsensors.highthree.ui.components.PrimaryButton
import edu.itu.softsensors.highthree.ui.components.StatusDot
import edu.itu.softsensors.highthree.ui.components.TabHeader
import edu.itu.softsensors.highthree.vision.BodyPart

/**
 * Home (PDF frame 1, adapted): the active body part and its live tracking state, visible parts, shortcuts.
 * Deliberately no patient data here (device/part-focused Home, Section 2.4 of the report).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(onTrack: () -> Unit, onSessions: () -> Unit, onPatients: () -> Unit, onExercises: () -> Unit, onWearableDemo: () -> Unit = {}) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val lang = LocalLang.current
    val settings by c.settings.state.collectAsStateWithLifecycle()
    val frame by c.engine.frames.collectAsStateWithLifecycle()
    val angles by c.hub.angles.collectAsStateWithLifecycle()
    val granted by c.cameraGranted.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TabHeader(s.home)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            UpdateBanner()
            HtCard(onClick = onTrack) {
                Eyebrow(s.activeBodyPart)
                Spacer(Modifier.height(6.dp))
                val sel = settings.selectedPart
                val name = if (sel == BodyPart.AUTO) {
                    s.part(BodyPart.AUTO, lang) + (angles.part?.let { " · " + s.part(it, lang) } ?: "")
                } else s.part(sel, lang)
                Text(name, style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(ok = angles.inView, warn = frame.running && !angles.inView)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            !granted || !frame.running -> s.cameraOff
                            angles.inView -> s.tracking
                            else -> s.notInView
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "%.0f fps · %s pose model + hand · %s".format(frame.fps, settings.poseModel.label, frame.delegate.ifEmpty { settings.delegate.name }),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!granted) {
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(s.allowCamera, onTrack)
                }
            }

            HtCard {
                Eyebrow(s.visibleParts)
                Spacer(Modifier.height(8.dp))
                if (frame.visibleParts.isEmpty()) {
                    Text("None in view", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BodyPart.entries.filter { it in frame.visibleParts }.forEach { p ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (p == angles.part) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Text(
                                    s.part(p, lang), style = MaterialTheme.typography.labelLarge,
                                    color = if (p == angles.part) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            HtCard {
                ShortcutRow(s.sessions, "Saved calibrations and recordings", onSessions)
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ShortcutRow(s.patients, "P-07 · P-12 · P-18 and added patients", onPatients)
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ShortcutRow(s.wearableDemoRow, s.legSleeve, onWearableDemo)
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ShortcutRow(s.exercises, s.underDevelopment, onExercises)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun ShortcutRow(title: String, sub: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Shared "Under development" screen (Exercises, wearable settings). */
@Composable
fun UnderDevelopmentScreen(onBack: () -> Unit) {
    val s = LocalStrings.current
    Column(Modifier.fillMaxSize()) {
        edu.itu.softsensors.highthree.ui.components.BackBar(onBack, s.underDevelopment)
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(
                shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            ) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Text("Feature planned for later", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "This part of High Three is not available yet. Body-part tracking, guided calibration, patients and sessions work today.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            edu.itu.softsensors.highthree.ui.components.SecondaryButton("‹ Back to continue", onBack)
        }
    }
}
