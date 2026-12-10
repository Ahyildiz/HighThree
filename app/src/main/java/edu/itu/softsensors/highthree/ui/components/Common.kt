package edu.itu.softsensors.highthree.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import edu.itu.softsensors.highthree.ui.LocalStrings
import edu.itu.softsensors.highthree.ui.theme.Accent
import edu.itu.softsensors.highthree.ui.theme.Ok
import edu.itu.softsensors.highthree.ui.theme.Warn

/** Brand mark used on tab screens. */
@Composable
fun Brand(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text("///", color = Accent, fontWeight = FontWeight.Black, fontSize = 20.sp)
        Spacer(Modifier.width(6.dp))
        Text("High Three", fontWeight = FontWeight.Bold, fontSize = 20.sp)
    }
}

/** Tab-screen header: brand + big title. */
@Composable
fun TabHeader(title: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp)) {
        Brand()
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.headlineMedium)
    }
}

/** The same top-left "‹ Back" on every sub-page (U3), with an optional title. */
@Composable
fun BackBar(onBack: () -> Unit, title: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹ " + LocalStrings.current.back,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 10.dp),
            )
            Spacer(Modifier.weight(1f))
            trailing?.invoke()
        }
        if (title != null) {
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 8.dp))
        }
    }
}

@Composable
fun HtCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth()
    Surface(
        modifier = if (onClick != null) m.clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick) else m,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
    ) { Column(Modifier.padding(16.dp), content = content) }
}

/** Small caps label above a value ("ACTIVE BODY PART"). */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(26.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick, enabled = enabled,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** Single-select chips with a visible radio dot (U1: one choice must look like one choice). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> RadioChips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val sel = o == selected
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline),
                modifier = Modifier.clip(RoundedCornerShape(18.dp)).clickable { onSelect(o) },
            ) {
                Row(Modifier.padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = sel, onClick = { onSelect(o) }, modifier = Modifier.size(32.dp),
                        colors = RadioButtonDefaults.colors(selectedColor = Accent, unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    )
                    Text(label(o), style = MaterialTheme.typography.labelLarge, color = if (sel) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

/** Radio list rows (settings / pickers). */
@Composable
fun <T> RadioList(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit, sub: ((T) -> String?)? = null) {
    Column {
        options.forEach { o ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onSelect(o) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = o == selected, onClick = { onSelect(o) }, colors = RadioButtonDefaults.colors(selectedColor = Accent))
                Column {
                    Text(label(o), style = MaterialTheme.typography.bodyLarge)
                    sub?.invoke(o)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
fun StatusDot(ok: Boolean, warn: Boolean = false) {
    Box(Modifier.size(10.dp).clip(CircleShape).background(if (ok) Ok else if (warn) Warn else MaterialTheme.colorScheme.onSurfaceVariant))
}

/** ROM bar: track 0..[scaleMax], filled between min and max, tick at current value. */
@Composable
fun RomBar(value: Float?, min: Float?, max: Float?, scaleMin: Float = 0f, scaleMax: Float = 180f, modifier: Modifier = Modifier) {
    val span = (scaleMax - scaleMin).coerceAtLeast(1f)
    fun frac(v: Float) = ((v - scaleMin) / span).coerceIn(0f, 1f)
    Box(modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        if (min != null && max != null) {
            Row(Modifier.fillMaxWidth()) {
                val a = frac(min); val b = frac(max)
                if (a > 0f) Spacer(Modifier.weight(a))
                Box(Modifier.weight((b - a).coerceAtLeast(0.01f)).fillMaxHeight().background(Accent.copy(alpha = 0.45f)))
                if (1f - b > 0f) Spacer(Modifier.weight(1f - b))
            }
        }
        if (value != null) {
            Row(Modifier.fillMaxWidth()) {
                val f = frac(value)
                if (f > 0f) Spacer(Modifier.weight(f))
                Box(Modifier.width(4.dp).fillMaxHeight().background(MaterialTheme.colorScheme.onSurface))
                if (1f - f > 0f) Spacer(Modifier.weight(1f - f))
            }
        }
    }
}

@Composable
fun AngleCard(label: String, value: Float?, min: Float?, max: Float?, modifier: Modifier = Modifier, scaleMin: Float = 0f, scaleMax: Float = 180f) {
    Surface(
        modifier = modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value?.let { "%.0f°".format(it) } ?: "—", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(6.dp))
            RomBar(value, min, max, scaleMin, scaleMax)
            Text(
                if (min != null && max != null) "ROM %.0f–%.0f° (%.0f°)".format(min, max, max - min) else "ROM —",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 1/5 … 5/5 step indicator. */
@Composable
fun StepIndicator(current: Int, total: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(total) { i ->
            Box(
                Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp))
                    .background(if (i < current) Accent else MaterialTheme.colorScheme.surfaceVariant),
            )
        }
    }
}
