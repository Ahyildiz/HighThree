package edu.itu.softsensors.highthree.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import edu.itu.softsensors.highthree.data.AngleSeries
import edu.itu.softsensors.highthree.ui.theme.Accent
import androidx.compose.foundation.background

/** Series colours: accent first, then neutral greys / one blue so traces stay distinguishable. */
val SERIES_COLORS = listOf(Accent, Color(0xFF3D7BFF), Color(0xFF8E8E8E), Color(0xFF2EAD5B), Color(0xFFB04DFF), Color(0xFFE0A100))

data class ChartMark(val tMs: Long, val label: String, val color: Color = Color(0xFFE53935))

/** Simple multi-line angle chart (degrees over time) with optional vertical event marks. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AngleChart(
    series: AngleSeries,
    modifier: Modifier = Modifier,
    ids: List<String> = series.values.keys.toList(),
    labels: Map<String, String> = emptyMap(),
    marks: List<ChartMark> = emptyList(),
    highlight: String? = null,
    height: Int = 180,
) {
    val grid = MaterialTheme.colorScheme.outline
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier) {
        if (series.tMs.size < 2) {
            Box(Modifier.fillMaxWidth().height(height.dp), contentAlignment = Alignment.Center) {
                Text("No data yet", color = textColor, style = MaterialTheme.typography.bodyMedium)
            }
            return@Column
        }
        val all = ids.flatMap { series.values[it].orEmpty().filterNotNull().filter { v -> !v.isNaN() } }
        val lo = (all.minOrNull() ?: 0f).let { minOf(it, 0f) }
        val hi = (all.maxOrNull() ?: 90f).let { maxOf(it, lo + 10f) }
        val t0 = series.tMs.first(); val t1 = series.tMs.last().coerceAtLeast(t0 + 1)
        Canvas(Modifier.fillMaxWidth().height(height.dp)) {
            val w = size.width; val h = size.height
            fun x(t: Long) = (t - t0).toFloat() / (t1 - t0) * w
            fun y(v: Float) = h - (v - lo) / (hi - lo) * h
            for (g in 0..3) {
                val yy = h * g / 3f
                drawLine(grid.copy(alpha = 0.5f), Offset(0f, yy), Offset(w, yy), strokeWidth = 1f)
            }
            ids.forEachIndexed { i, id ->
                val col = SERIES_COLORS[i % SERIES_COLORS.size]
                val vals = series.values[id] ?: return@forEachIndexed
                val p = Path(); var pen = false
                for (k in series.tMs.indices) {
                    val v = vals.getOrNull(k)
                    if (v == null || v.isNaN()) { pen = false; continue }
                    if (!pen) p.moveTo(x(series.tMs[k]), y(v)) else p.lineTo(x(series.tMs[k]), y(v))
                    pen = true
                }
                val strong = highlight == null || highlight == id
                drawPath(p, col.copy(alpha = if (strong) 1f else 0.3f), style = Stroke(width = if (highlight == id) 5f else 3f))
            }
            for (m in marks) {
                if (m.tMs < t0 || m.tMs > t1) continue
                drawLine(m.color, Offset(x(m.tMs), 0f), Offset(x(m.tMs), h), strokeWidth = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            }
        }
        Row {
            Text("%.0f°–%.0f°".format(lo, hi), style = MaterialTheme.typography.labelSmall, color = textColor)
            Spacer(Modifier.weight(1f))
            Text(fmtClock(t1 - t0), style = MaterialTheme.typography.labelSmall, color = textColor)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ids.forEachIndexed { i, id ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(SERIES_COLORS[i % SERIES_COLORS.size]))
                    Spacer(Modifier.width(4.dp))
                    Text(labels[id] ?: id, style = MaterialTheme.typography.bodyMedium)
                }
            }
            marks.forEach { m -> Text("┆ ${fmtClock(m.tMs)} ${m.label}", style = MaterialTheme.typography.bodyMedium, color = m.color) }
        }
    }
}

fun fmtClock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(s / 60, s % 60)
}
