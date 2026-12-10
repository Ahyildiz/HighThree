package edu.itu.softsensors.highthree.vision

/** One landmark. Normalized (0..1 image coords) or world (metres) depending on the list it lives in. */
data class Lm(val x: Float, val y: Float, val z: Float, val visibility: Float = 1f) {
    operator fun minus(o: Lm) = Lm(x - o.x, y - o.y, z - o.z)
}

enum class Side { LEFT, RIGHT }

/** One detected hand. [side] is the anatomical side of the person (already corrected for camera/mirroring). */
data class HandResult(
    val side: Side,
    val score: Float,
    val landmarks: List<Lm>,
    val world: List<Lm>,
    /**
     * True when the image MediaPipe saw was mirrored (self-test selfie images); live camera buffers are not. With [side]
     * this gives the chirality of the [world] geometry, which fixes the palm-normal sign for MCP flexion.
     */
    val imageMirrored: Boolean = false,
    /**
     * Chirality of [world] taken straight from MediaPipe's raw label ("Right" -> true), set by the live/self-test
     * conversion. The world points follow MediaPipe's own label, so this never changes when [side] is corrected for
     * the camera facing, the user's Swap override or the handedness smoother. Null = derive from
     * [side] + [imageMirrored] (synthetic test frames, recorded fixtures).
     */
    val geometryRight: Boolean? = null,
) {
    /**
     * Whether the [world] points, in MediaPipe's axes (x/y along the image MediaPipe saw, z away from the camera), form
     * a right-handed hand. Measured on the phone (docs/data/live_joints_flat_fist.csv, left hand, palm to the
     * front camera, un-mirrored buffer): MediaPipe's world landmarks follow its selfie-convention label, i.e. they are
     * the MIRROR image of the anatomical hand when the input is not mirrored (and anatomical when it is). The
     * An earlier rule had this inverted, which made every fist MCP read about -45°.
     */
    val rightHandedGeometry: Boolean get() = geometryRight ?: ((side == Side.RIGHT) == imageMirrored)
}

/**
 * Everything the UI needs from one tracking step. Coordinates in [pose]/[hands] are normalized to the
 * upright (rotated, and for the front camera mirrored) analysis image of size [imageWidth] x [imageHeight].
 */
data class TrackingFrame(
    val timestampMs: Long = 0L,
    val pose: List<Lm>? = null,
    val poseWorld: List<Lm>? = null,
    val hands: List<HandResult> = emptyList(),
    val visibleParts: Set<BodyPart> = emptySet(),
    val poseMs: Float = 0f,
    val handMs: Float = 0f,
    val fps: Float = 0f,
    val imageWidth: Int = 0,
    val imageHeight: Int = 0,
    val running: Boolean = false,
    val delegate: String = "",
    val poseModel: String = "",
    val error: String? = null,
) {
    fun hand(side: Side): HandResult? = hands.filter { it.side == side }.maxByOrNull { it.score }

    companion object {
        val EMPTY = TrackingFrame()
    }
}
