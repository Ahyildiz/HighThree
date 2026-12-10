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
                for (hp in listOf(edu.itu.softsensors.highthree.vision.BodyPart.HAND_L, edu.itu.softsensors.highthree.vision.BodyPart.HAND_R)) {
                    val open = st.handZero[hp.name]?.isNotEmpty() == true
                    val fist = st.handFist[hp.name]?.isNotEmpty() == true
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.part(hp, st.language), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${s.calOpen}: ${if (open) s.calCustom else s.calDefault} · ${s.calFist}: ${if (fist) s.calCustom else s.calDefault}",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (fist) {
                                // joints whose captured fist failed the span check fall back to the default span
                                val v = edu.itu.softsensors.highthree.vision.HandCalibration.validate(st.handZero[hp.name], st.handFist[hp.name])
                                Text(
                                    "${s.calFist}: ${v.fist.size}/${v.total} ${s.calJointsUsed}",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        edu.itu.softsensors.highthree.ui.components.SecondaryButton(s.calReset, { c.hub.resetCalibration(hp) }, enabled = open || fist)
                    }
                }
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
            Text(
                "High Three Tracker 0.1 · MediaPipe pose + hand landmarkers · no data leaves the phone",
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
