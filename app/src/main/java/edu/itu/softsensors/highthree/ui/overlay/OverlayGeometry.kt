package edu.itu.softsensors.highthree.ui.overlay

import edu.itu.softsensors.highthree.vision.BodyPart
import edu.itu.softsensors.highthree.vision.HandIdx
import edu.itu.softsensors.highthree.vision.Lm
import edu.itu.softsensors.highthree.vision.PartVisibility
import edu.itu.softsensors.highthree.vision.PoseIdx
import edu.itu.softsensors.highthree.vision.Side
import edu.itu.softsensors.highthree.vision.TrackingFrame
import kotlin.math.cos
import kotlin.math.sin

/* Pure-Kotlin geometry for the skeleton overlay: no Android / Compose imports, so it is unit-testable and the
 * same model is drawn by the Compose Canvas (live) and by an android.graphics.Canvas (headless self-test). */

data class P(val x: Float, val y: Float)
data class Seg(val a: P, val b: P, val accent: Boolean)
data class Dot(val p: P, val accent: Boolean)
data class Label(val p: P, val text: String)
data class OverlayModel(
    val segs: List<Seg> = emptyList(),
    val dots: List<Dot> = emptyList(),
    val labels: List<Label> = emptyList(),
    val ghost: List<Pair<P, P>> = emptyList(),
)

/** Points in a unit box (x right, y down) + edges; scaled into the view by [OverlayGeometry]. */
data class GhostPose(val points: List<P>, val edges: List<Pair<Int, Int>>)

object OverlayGeometry {

    /** Maps normalized image coords to view pixels like PreviewView FILL_CENTER (scale to cover, centre crop). */
    class Mapper(imgW: Int, imgH: Int, private val viewW: Float, viewH: Float, private val flipX: Boolean) {
        private val iw = if (imgW > 0) imgW.toFloat() else viewW
        private val ih = if (imgH > 0) imgH.toFloat() else viewH
        private val s = maxOf(viewW / iw, viewH / ih)
        private val ox = (viewW - iw * s) / 2f
        private val oy = (viewH - ih * s) / 2f
        fun map(x: Float, y: Float): P {
            val px = x * iw * s + ox
            return P(if (flipX) viewW - px else px, y * ih * s + oy)
        }
        fun map(l: Lm) = map(l.x, l.y)
    }

    private val HAND_LABEL_AT = mapOf("thumb" to 2, "index" to 6, "middle" to 10, "ring" to 14, "pinky" to 18)

    /**
     * @param part the concrete part being measured (accent colour); null = everything grey.
     * @param labels joint id (pose parts) or finger id (hands) -> value in degrees.
     */
    fun build(
        frame: TrackingFrame,
        part: BodyPart?,
        labels: Map<String, Float>,
        showLabels: Boolean,
        viewW: Float,
        viewH: Float,
        flipX: Boolean,
        ghost: GhostPose? = null,
    ): OverlayModel {
        val m = Mapper(frame.imageWidth, frame.imageHeight, viewW, viewH, flipX)
        val segs = ArrayList<Seg>(64)
        val dots = ArrayList<Dot>(80)
        val texts = ArrayList<Label>()
        val minV = PartVisibility.MIN_VISIBILITY

        frame.pose?.let { pose ->
            val accentIdx: Set<Int> = when {
                part == null || part.isHand -> emptySet()
                else -> (part.poseLandmarks + part.joints.flatMap { listOf(it.a, it.b, it.c) }).toSet()
            }
            for ((a, b) in PoseIdx.EDGES) {
                if (a >= pose.size || b >= pose.size) continue
                if (pose[a].visibility < minV || pose[b].visibility < minV) continue
                segs += Seg(m.map(pose[a]), m.map(pose[b]), a in accentIdx && b in accentIdx)
            }
            for (i in 11 until minOf(33, pose.size)) {
                if (pose[i].visibility >= minV) dots += Dot(m.map(pose[i]), i in accentIdx)
            }
            if (showLabels && part != null && !part.isHand) {
                for (j in part.joints) {
                    val v = labels[j.id] ?: continue
                    if (j.b < pose.size) texts += Label(m.map(pose[j.b]), "%.0f°".format(v))
                }
            }
        }
        for (h in frame.hands) {
            val acc = part != null && part.isHand && part.side == h.side
            val l = h.landmarks
            if (l.size < 21) continue
            for ((a, b) in HandIdx.EDGES) segs += Seg(m.map(l[a]), m.map(l[b]), acc)
            for (p in l) dots += Dot(m.map(p), acc)
            if (showLabels && acc) {
                for ((finger, idx) in HAND_LABEL_AT) {
                    val v = labels[finger] ?: continue
                    texts += Label(m.map(l[idx]), "%.0f°".format(v))
                }
            }
        }

        val ghostSegs = ghost?.let { g -> placeGhost(g, frame, part, m, viewW, viewH) } ?: emptyList()
        return OverlayModel(segs, dots, texts, ghostSegs)
    }

    /** Places the ghost over the tracked part's bounding box when visible, else in the centre of the view. */
    private fun placeGhost(g: GhostPose, frame: TrackingFrame, part: BodyPart?, m: Mapper, vw: Float, vh: Float): List<Pair<P, P>> {
        val pts: List<P> = when {
            part == null -> emptyList()
            part.isHand -> frame.hand(part.side!!)?.landmarks?.map { m.map(it) } ?: emptyList()
            else -> frame.pose?.let { pose -> part.poseLandmarks.filter { it < pose.size && pose[it].visibility >= 0.5f }.map { m.map(pose[it]) } } ?: emptyList()
        }
        val (cx, cy, size) = if (pts.size >= 3) {
            val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
            val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
            Triple((minX + maxX) / 2, (minY + maxY) / 2, maxOf(maxX - minX, maxY - minY).coerceAtLeast(vh * 0.25f))
        } else Triple(vw / 2, vh / 2, minOf(vw, vh) * 0.7f)
        fun place(p: P) = P(cx + (p.x - 0.5f) * size, cy + (p.y - 0.5f) * size)
        return g.edges.mapNotNull { (a, b) ->
            if (a < g.points.size && b < g.points.size) place(g.points[a]) to place(g.points[b]) else null
        }
    }
}

/** Procedural target silhouettes for the guided poses (2D, front view for hands/arms, side view for legs). */
object Ghosts {
    private const val DEG = (Math.PI / 180.0).toFloat()

    /** @param flex finger id -> flexion in degrees (sum over the finger's joints, 0 = straight). */
    fun hand(flex: Map<String, Float>, side: Side): GhostPose {
        val pts = ArrayList<P>(21)
        val mir = if (side == Side.LEFT) -1f else 1f
        fun mx(x: Float) = 0.5f + (x - 0.5f) * mir
        pts += P(0.5f, 0.95f) // wrist 0
        // thumb 1..4, CMC low on the palm, pointing up-out
        val thumbF = (flex["thumb"] ?: 0f).coerceIn(0f, 200f)
        var dir = (-135f + thumbF * 0.45f) * DEG
        var cur = P(0.38f, 0.83f)
        pts += P(mx(cur.x), cur.y)
        for (len in floatArrayOf(0.13f, 0.10f, 0.09f)) {
            cur = P(cur.x + cos(dir) * len, cur.y + sin(dir) * len)
            pts += P(mx(cur.x), cur.y)
            dir += thumbF / 3f * 0.3f * DEG
        }
        val bases = listOf("index" to P(0.40f, 0.55f), "middle" to P(0.50f, 0.52f), "ring" to P(0.60f, 0.55f), "pinky" to P(0.69f, 0.60f))
        val lens = mapOf(
            "index" to floatArrayOf(0.17f, 0.10f, 0.08f), "middle" to floatArrayOf(0.19f, 0.11f, 0.08f),
            "ring" to floatArrayOf(0.17f, 0.10f, 0.08f), "pinky" to floatArrayOf(0.13f, 0.08f, 0.07f),
        )
        for ((name, base) in bases) {
            pts += P(mx(base.x), base.y)
            val total = (flex[name] ?: 0f).coerceIn(0f, 270f)
            var c = 0f
            var p = base
            val spread = (base.x - 0.5f) * 0.4f
            for (len in lens.getValue(name)) {
                c += total / 3f
                val step = len * cos(c * DEG)
                p = P(p.x + spread * len, p.y - step)
                pts += P(mx(p.x), p.y)
            }
        }
        return GhostPose(pts, HandIdx.EDGES)
    }

    /** Front view arm: [shoulder] elevation from the trunk, [elbowFlex] flexion (0 = straight). */
    fun arm(shoulder: Float, elbowFlex: Float, side: Side): GhostPose {
        val out = if (side == Side.LEFT) -1f else 1f
        val sh = P(0.5f, 0.2f); val hip = P(0.5f, 0.85f); val other = P(0.5f - out * 0.3f, 0.2f)
        val a1 = (90f - shoulder * out) * DEG // 90 = straight down
        val el = P(sh.x + cos(a1) * 0.3f * 1f, sh.y + sin(a1) * 0.3f)
        val a2 = a1 - elbowFlex * out * DEG
        val wr = P(el.x + cos(a2) * 0.27f, el.y + sin(a2) * 0.27f)
        val hand = P(wr.x + cos(a2) * 0.07f, wr.y + sin(a2) * 0.07f)
        return GhostPose(listOf(sh, el, wr, hand, hip, other), listOf(0 to 1, 1 to 2, 2 to 3, 0 to 4, 0 to 5))
    }

    /** Side view leg: hip flexion, knee flexion, ankle plantarflexion (degrees). */
    fun leg(hipFlex: Float, kneeFlex: Float, ankle: Float): GhostPose {
        val sh = P(0.5f, 0.02f); val hip = P(0.5f, 0.42f)
        val a1 = (90f - hipFlex) * DEG
        val knee = P(hip.x + cos(a1) * 0.27f, hip.y + sin(a1) * 0.27f)
        val a2 = a1 + kneeFlex * DEG
        val ank = P(knee.x + cos(a2) * 0.26f, knee.y + sin(a2) * 0.26f)
        val a3 = a2 - (90f - ankle) * DEG
        val toe = P(ank.x + cos(a3) * 0.1f, ank.y + sin(a3) * 0.1f)
        return GhostPose(listOf(sh, hip, knee, ank, toe), listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4))
    }
}
