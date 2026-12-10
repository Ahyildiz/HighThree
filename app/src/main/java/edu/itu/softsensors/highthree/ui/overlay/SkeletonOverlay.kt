package edu.itu.softsensors.highthree.ui.overlay

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import edu.itu.softsensors.highthree.vision.BodyPart
import edu.itu.softsensors.highthree.vision.TrackingFrame

/** Shared overlay draw-time collector (read by the self-test and the debug line on Track). */
object OverlayTiming {
    val stats = edu.itu.softsensors.highthree.vision.LatencyStats(2000)
}

/**
 * Skeleton lines + joints over the camera preview. The measured part is drawn in [accent], everything else grey;
 * optional angle labels; optional dashed "ghost" target silhouette during guided capture.
 */
@Composable
fun SkeletonOverlay(
    frame: TrackingFrame,
    part: BodyPart?,
    labels: Map<String, Float>,
    showLabels: Boolean,
    flipX: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    ghost: GhostPose? = null,
) {
    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 34f; typeface = Typeface.DEFAULT_BOLD; color = android.graphics.Color.WHITE }
    }
    val bgPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAA000000.toInt() } }
    Canvas(modifier) {
        val t0 = System.nanoTime()
        val model = OverlayGeometry.build(frame, part, labels, showLabels, size.width, size.height, flipX, ghost)
        drawModel(model, accent, textPaint, bgPaint)
        OverlayTiming.stats.add((System.nanoTime() - t0) / 1e6f)
    }
}

private val GREY = Color(0xB3BDBDBD)
private val GHOST = Color(0xCCFFFFFF)

private fun DrawScope.drawModel(m: OverlayModel, accent: Color, text: Paint, bg: Paint) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))
    for ((a, b) in m.ghost) {
        drawLine(GHOST, Offset(a.x, a.y), Offset(b.x, b.y), strokeWidth = 10f, cap = StrokeCap.Round, pathEffect = dash)
    }
    for (s in m.segs) {
        drawLine(if (s.accent) accent else GREY, Offset(s.a.x, s.a.y), Offset(s.b.x, s.b.y), strokeWidth = if (s.accent) 7f else 4f, cap = StrokeCap.Round)
    }
    for (d in m.dots) {
        drawCircle(if (d.accent) accent else GREY, radius = if (d.accent) 8f else 5f, center = Offset(d.p.x, d.p.y))
    }
    if (m.labels.isNotEmpty()) {
        val nc = drawContext.canvas.nativeCanvas
        text.color = Color.White.toArgb()
        for (l in m.labels) {
            val w = text.measureText(l.text)
            val x = l.p.x + 14f; val y = l.p.y - 14f
            nc.drawRoundRect(x - 8f, y - 34f, x + w + 8f, y + 10f, 12f, 12f, bg)
            nc.drawText(l.text, x, y, text)
        }
    }
}

/** Same drawing on a plain android.graphics.Canvas (headless self-test; no Compose needed). */
object OverlayBitmapRenderer {
    fun draw(c: android.graphics.Canvas, m: OverlayModel, accentArgb: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        p.color = 0xCCFFFFFF.toInt(); p.strokeWidth = 10f
        for ((a, b) in m.ghost) c.drawLine(a.x, a.y, b.x, b.y, p)
        for (s in m.segs) {
            p.color = if (s.accent) accentArgb else 0xB3BDBDBD.toInt(); p.strokeWidth = if (s.accent) 7f else 4f
            c.drawLine(s.a.x, s.a.y, s.b.x, s.b.y, p)
        }
        for (d in m.dots) {
            p.color = if (d.accent) accentArgb else 0xB3BDBDBD.toInt()
            c.drawCircle(d.p.x, d.p.y, if (d.accent) 8f else 5f, p)
        }
        p.color = android.graphics.Color.WHITE; p.textSize = 34f
        for (l in m.labels) c.drawText(l.text, l.p.x + 14f, l.p.y - 14f, p)
    }
}
