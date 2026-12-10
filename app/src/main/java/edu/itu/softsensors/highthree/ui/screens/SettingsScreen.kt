package edu.itu.softsensors.highthree.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edu.itu.softsensors.highthree.LocalContainer
import edu.itu.softsensors.highthree.data.CameraFacing
import edu.itu.softsensors.highthree.data.DelegatePref
import edu.itu.softsensors.highthree.data.Lang
import edu.itu.softsensors.highthree.data.PoseModel
import edu.itu.softsensors.highthree.data.ThemePref
import edu.itu.softsensors.highthree.ui.LocalStrings
import edu.itu.softsensors.highthree.ui.components.Eyebrow
import edu.itu.softsensors.highthree.ui.components.HtCard
import edu.itu.softsensors.highthree.ui.components.RadioList
import edu.itu.softsensors.highthree.ui.components.TabHeader
import edu.itu.softsensors.highthree.ui.theme.Accent
import edu.itu.softsensors.highthree.vision.Smoothing

@Composable
fun SettingsScreen(onWearable: () -> Unit) {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val st by c.settings.state.collectAsStateWithLifecycle()
    val frame by c.engine.frames.collectAsStateWithLifecycle()
    fun upd(f: (edu.itu.softsensors.highthree.data.AppSettings) -> edu.itu.softsensors.highthree.data.AppSettings) = c.settings.update(f)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TabHeader(s.settings)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            HtCard {
                Eyebrow("Tracking")
                Spacer(Modifier.height(4.dp))
                Text("Pose model", style = MaterialTheme.typography.titleMedium)
                RadioList(PoseModel.entries, st.poseModel, { it.label }, { m -> upd { it.copy(poseModel = m) } }) {
                    if (it == PoseModel.LITE) "Faster, a little less precise" else "More precise (default)"
                }
                Text("Delegate", style = MaterialTheme.typography.titleMedium)
                RadioList(DelegatePref.entries, st.delegate, { it.name }, { d -> upd { it.copy(delegate = d) } }) {
                    if (it == DelegatePref.GPU) "Falls back to CPU automatically" + (if (frame.delegate == "CPU" && st.delegate == DelegatePref.GPU) " (active: CPU)" else "") else null
                }
                Text("Smoothing", style = MaterialTheme.typography.titleMedium)
                RadioList(Smoothing.entries, st.smoothing, { it.name.lowercase().replaceFirstChar(Char::uppercase) }, { v -> upd { it.copy(smoothing = v) } })
            }
            HtCard {
                Eyebrow("Camera")
                RadioList(CameraFacing.entries, st.camera, { if (it == CameraFacing.FRONT) "Front camera" else "Back camera" }, { v -> upd { it.copy(camera = v) } })
                SwitchRow("Mirror preview", "Front camera shows a mirror image", st.mirrorPreview) { v -> upd { it.copy(mirrorPreview = v) } }
                SwitchRow("Show angle labels", "Degrees next to the joints", st.showAngleLabels) { v -> upd { it.copy(showAngleLabels = v) } }
            }
            HtCard {
                Eyebrow(s.handCalibration)
                Text(s.handCalibrationHint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // One compact row per hand; the card wraps its content (the old full-width Reset
                // button squeezed the text column to zero width, which showed as a tall empty box)
                var anyCalibrated = false
                for (hp in listOf(edu.itu.softsensors.highthree.vision.BodyPart.HAND_L, edu.itu.softsensors.highthree.vision.BodyPart.HAND_R)) {
                    val open = st.handZero[hp.name]?.isNotEmpty() == true
                    val fist = st.handFist[hp.name]?.isNotEmpty() == true
                    val cal = open || fist
                    if (cal) anyCalibrated = true
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.part(hp, st.language), style = MaterialTheme.typography.bodyLarge)
                            val line = if (!cal) s.notCalibrated else {
                                val hc = edu.itu.softsensors.highthree.vision.HandCalibration
                                val v = hc.validate(st.handZero[hp.name], st.handFist[hp.name])
                                val date = st.handCalibratedAt[hp.name]?.let {
                                    " " + java.text.SimpleDateFormat("d MMM", if (st.language == Lang.TR) java.util.Locale("tr") else java.util.Locale.ENGLISH)
                                        .format(java.util.Date(it))
                                } ?: ""
                                "${s.calibrated}$date · ${s.calOpen} ${hc.fingersCovered(v.open)}/5 · ${s.calFist} ${hc.fingersCovered(v.fist)}/5 ${s.fingers}"
                            }
                            Text(
                                line, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                                color = if (cal) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                        if (cal) androidx.compose.material3.TextButton(onClick = { c.hub.resetCalibration(hp) }) {
                            Text(s.calReset, style = MaterialTheme.typography.labelLarge, color = Accent)
                        }
                    }
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = { c.hub.resetAllCalibration() }, enabled = anyCalibrated,
                    modifier = Modifier.padding(top = 10.dp),
                ) { Text(s.resetAll, style = MaterialTheme.typography.labelLarge) }
            }
            HtCard {
                Eyebrow(s.theme)
                RadioList(ThemePref.entries, st.theme, { it.name.lowercase().replaceFirstChar(Char::uppercase) }, { v -> upd { it.copy(theme = v) } })
                Eyebrow(s.language)
                RadioList(Lang.entries, st.language, { if (it == Lang.EN) "English" else "Türkçe" }, { v -> upd { it.copy(language = v) } }) {
                    if (it == Lang.TR) "Main labels" else null
                }
            }
            HtCard {
                ShortcutRow("Wearable settings", "Glove / insole configuration — " + s.underDevelopment, onWearable)
            }
            HtCard { UpdateSettingsRow() }
            Text(
                "High Three Tracker ${c.updates.currentName} · MediaPipe pose + hand landmarkers · no data leaves the phone",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = Accent))
    }
}
