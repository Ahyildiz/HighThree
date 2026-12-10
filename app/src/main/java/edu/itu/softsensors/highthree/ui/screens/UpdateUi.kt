package edu.itu.softsensors.highthree.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edu.itu.softsensors.highthree.LocalContainer
import edu.itu.softsensors.highthree.ui.LocalStrings
import edu.itu.softsensors.highthree.ui.Strings
import edu.itu.softsensors.highthree.ui.components.HtCard
import edu.itu.softsensors.highthree.ui.theme.Accent
import edu.itu.softsensors.highthree.update.UpdateInfo
import edu.itu.softsensors.highthree.update.UpdateState

/** One-line status of the self-update (Settings row, banner subline). */
fun updateStatusText(st: UpdateState, s: Strings, current: String): String = when (st) {
    UpdateState.Idle -> "${s.version} $current"
    UpdateState.Checking -> s.checking
    is UpdateState.UpToDate -> s.upToDate.format(st.versionName)
    is UpdateState.Available -> s.updateAvailable.format(st.info.versionName) + (if (st.info.notes.isNotBlank()) " — ${st.info.notes}" else "")
    is UpdateState.Downloading -> s.downloading.format(st.percent)
    is UpdateState.NeedsPermission -> s.allowInstalls
    is UpdateState.Ready -> s.openingInstaller
    is UpdateState.Failed -> when (st.reason) {
        "offline" -> s.updateOffline
        "invalid" -> s.updateInvalid
        "checksum" -> s.updateChecksum
        else -> s.updateDownloadFailed
    }
}

private fun UpdateState.info(): UpdateInfo? = when (this) {
    is UpdateState.Available -> info
    is UpdateState.Downloading -> info
    is UpdateState.NeedsPermission -> info
    is UpdateState.Ready -> info
    is UpdateState.Failed -> info
    else -> null
}

/** Home banner: "Update 0.1.N available — notes" with Install and ✕ (dismissed per version). */
@Composable
fun UpdateBanner() {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val st by c.updates.state.collectAsStateWithLifecycle()
    val dismissed by c.updates.dismissedCode.collectAsStateWithLifecycle()
    val info = st.info() ?: return
    if (st is UpdateState.Available && info.versionCode == dismissed) return
    HtCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.updateAvailable.format(info.versionName), style = MaterialTheme.typography.titleMedium)
                val sub = if (st is UpdateState.Available) info.notes else updateStatusText(st, s, c.updates.currentName)
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val busy = st is UpdateState.Downloading || st is UpdateState.Ready
            if (!busy) TextButton(onClick = { c.updates.install(info) }) {
                Text(s.install, style = MaterialTheme.typography.labelLarge, color = Accent)
            }
            if (st is UpdateState.Available) TextButton(onClick = { c.updates.dismiss(info) }) {
                Text("✕", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val d = st
        if (d is UpdateState.Downloading) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { d.percent / 100f }, modifier = Modifier.fillMaxWidth(), color = Accent)
        }
    }
}

/** Settings row: "Check for updates" + result line. */
@Composable
fun UpdateSettingsRow() {
    val c = LocalContainer.current
    val s = LocalStrings.current
    val st by c.updates.state.collectAsStateWithLifecycle()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.checkForUpdates, style = MaterialTheme.typography.bodyLarge)
            Text(updateStatusText(st, s, c.updates.currentName), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        val info = st.info()
        if (info != null && st !is UpdateState.Downloading && st !is UpdateState.Ready) {
            TextButton(onClick = { c.updates.install(info) }) { Text(s.install, style = MaterialTheme.typography.labelLarge, color = Accent) }
        } else if (st !is UpdateState.Checking && st !is UpdateState.Downloading) {
            TextButton(onClick = { c.updates.check() }) { Text("↻", style = MaterialTheme.typography.titleMedium, color = Accent) }
        }
    }
}
