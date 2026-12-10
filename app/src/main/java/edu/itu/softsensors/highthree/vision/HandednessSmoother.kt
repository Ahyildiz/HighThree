package edu.itu.softsensors.highthree.vision

import kotlin.math.hypot

/**
 * Stabilises MediaPipe's per-frame handedness label. Pure Kotlin.
 *
 * Each detected hand is matched to a track by wrist position (nearest previous wrist within [matchDist], in
 * normalized image units). Each track keeps the last [window] labels whose score is >= [minScore]; the label it
 * reports only flips when the other side holds at least [switchShare] of a full-enough window. When two hands in
 * one frame end up with the same side, the one with the weaker vote share gets the other side.
 *
 * Input sides must already be mirror-corrected (done once in LandmarkEngine.convertHands); this class never flips
 * sides on its own except for the two-hands conflict above.
 */
class HandednessSmoother(
    private val window: Int = 10,
    private val minScore: Float = 0.6f,
    private val switchShare: Float = 0.7f,
    private val matchDist: Float = 0.25f,
    private val maxMissed: Int = 5,
    private val confirmVotes: Int = 3,
) {
    /** Last confirmed side of a lone hand; a new, unconfirmed lone track reports it instead of its raw label. */
    private var lastSide: Side? = null
    private class Track(var x: Float, var y: Float) {
        val votes = ArrayDeque<Side>()
        var stable: Side? = null
        var missed = 0
        fun share(s: Side) = if (votes.isEmpty()) 0f else votes.count { it == s }.toFloat() / votes.size
    }

    private val tracks = mutableListOf<Track>()

    fun reset() { tracks.clear(); lastSide = null }

    val trackCount get() = tracks.size

    @Synchronized
    fun update(hands: List<HandResult>): List<HandResult> {
        val wrists = hands.map { it.landmarks.firstOrNull() }
        // greedy nearest-pair matching
        val pairs = ArrayList<Triple<Float, Int, Int>>()
        for ((hi, w) in wrists.withIndex()) {
            if (w == null) continue
            for ((ti, t) in tracks.withIndex()) {
                val d = hypot(w.x - t.x, w.y - t.y)
                if (d <= matchDist) pairs += Triple(d, hi, ti)
            }
        }
        pairs.sortBy { it.first }
        val handTrack = arrayOfNulls<Track>(hands.size)
        val usedTracks = HashSet<Int>()
        for ((_, hi, ti) in pairs) {
            if (handTrack[hi] != null || ti in usedTracks) continue
            handTrack[hi] = tracks[ti]; usedTracks += ti
        }
        // unmatched tracks age out
        val matched = handTrack.filterNotNull().toSet()
        tracks.forEach { if (it !in matched) it.missed++ }
        tracks.removeAll { it.missed > maxMissed }
        // new tracks for unmatched hands
        for (i in hands.indices) {
            if (handTrack[i] == null) {
                val w = wrists[i]
                val t = Track(w?.x ?: 0.5f, w?.y ?: 0.5f)
                tracks += t; handTrack[i] = t
            }
        }
        // vote
        val sides = arrayOfNulls<Side>(hands.size)
        for ((i, h) in hands.withIndex()) {
            val t = handTrack[i]!!
            wrists[i]?.let { t.x = it.x; t.y = it.y }
            t.missed = 0
            if (h.score >= minScore) {
                t.votes.addLast(h.side)
                if (t.votes.size > window) t.votes.removeFirst()
            }
            val cur = t.stable
            if (cur == null) {
                // a new track only commits after [confirmVotes] votes, so a mislabelled first frame or two when a
                // hand (re-)enters the view cannot flip the side (live_joints_check2.csv, 64.3 s)
                if (t.votes.size >= confirmVotes) {
                    val recent = t.votes.takeLast(confirmVotes)
                    if (recent.all { it == recent.first() }) t.stable = recent.first()
                }
            } else {
                val other = opposite(cur)
                if (t.votes.size >= window / 2 && t.share(other) >= switchShare) t.stable = other
            }
            sides[i] = t.stable ?: (if (hands.size == 1) lastSide else null) ?: h.side
        }
        if (hands.size == 1) handTrack[0]!!.stable?.let { lastSide = it }
        // two hands, one side: the less certain one takes the other side
        if (hands.size == 2 && sides[0] == sides[1]) {
            val s = sides[0]!!
            val weaker = if (handTrack[0]!!.share(s) >= handTrack[1]!!.share(s)) 1 else 0
            sides[weaker] = opposite(s)
        }
        return hands.mapIndexed { i, h -> if (sides[i] == h.side) h else h.copy(side = sides[i]!!) }
    }

    private fun majority(t: Track): Side =
        if (t.votes.count { it == Side.LEFT } > t.votes.size / 2) Side.LEFT
        else if (t.votes.count { it == Side.RIGHT } > t.votes.size / 2) Side.RIGHT
        else t.votes.last()

    companion object {
        fun opposite(s: Side) = if (s == Side.LEFT) Side.RIGHT else Side.LEFT

        /**
         * The single place that turns a MediaPipe handedness label into the person's anatomical side.
         * MediaPipe assumes a mirrored (selfie) image: front-camera frames are mirrored before inference so the
         * label is used as-is; un-mirrored (back-camera) frames get it swapped.
         */
        fun anatomicalSide(mediapipeLabel: String?, imageMirrored: Boolean): Side {
            val s = if (mediapipeLabel.equals("Left", ignoreCase = true)) Side.LEFT else Side.RIGHT
            return if (imageMirrored) s else opposite(s)
        }

        /**
         * Live camera rule. Measured on the OnePlus: FRONT camera (palm toward the phone,
         * recording of a left hand) -> MediaPipe's label is the opposite hand, swap it; BACK camera (phone above the
         * desk, user report 2026-12-10) -> the label is already the anatomical hand, keep it. [swapOverride] is the
         * user's "L/R wrong? Swap" field fallback (AppSettings.swapHands) and flips the result.
         */
        fun liveSide(mediapipeLabel: String?, frontCamera: Boolean, swapOverride: Boolean = false): Side {
            val s = anatomicalSide(mediapipeLabel, imageMirrored = !frontCamera)
            return if (swapOverride) opposite(s) else s
        }

        /** World-landmark chirality: follows MediaPipe's raw label, whatever side is finally shown. */
        fun geometryRight(mediapipeLabel: String?): Boolean = !mediapipeLabel.equals("Left", ignoreCase = true)
    }
}
