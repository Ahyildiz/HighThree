package edu.itu.softsensors.highthree.vision

/**
 * Maps normalized landmarks from the raw camera buffer (as delivered, not rotated, not mirrored) into the
 * upright view the UI draws: first rotate clockwise by [rotationDeg] (CameraX `rotationDegrees`), then mirror
 * horizontally for the front camera. Pure Kotlin.
 */
object FrameTransform {
    fun toUpright(x: Float, y: Float, rotationDeg: Int, mirror: Boolean): Pair<Float, Float> {
        var (u, v) = when (((rotationDeg % 360) + 360) % 360) {
            90 -> (1f - y) to x
            180 -> (1f - x) to (1f - y)
            270 -> y to (1f - x)
            else -> x to y
        }
        if (mirror) u = 1f - u
        return u to v
    }

    fun toUpright(lm: Lm, rotationDeg: Int, mirror: Boolean): Lm {
        val (u, v) = toUpright(lm.x, lm.y, rotationDeg, mirror)
        return lm.copy(x = u, y = v)
    }

    /** Size of the upright image for a raw buffer of [w] x [h]. */
    fun uprightSize(w: Int, h: Int, rotationDeg: Int): Pair<Int, Int> =
        if (((rotationDeg % 360) + 360) % 360 == 90 || ((rotationDeg % 360) + 360) % 360 == 270) h to w else w to h
}
