package edu.itu.softsensors.highthree.vision

/**
 * Which landmarkers run for a body-part selection.
 * [poseStride] = run pose on every n-th camera frame (hand runs on every frame).
 */
data class ModelPlan(val pose: Boolean, val hand: Boolean, val poseStride: Int = 1) {
    val label: String
        get() = when {
            pose && hand -> if (poseStride > 1) "pose/$poseStride+hand" else "pose+hand"
            pose -> "pose"
            hand -> "hand"
            else -> "none"
        }

    companion object {
        val BOTH = ModelPlan(pose = true, hand = true)
        val POSE_ONLY = ModelPlan(pose = true, hand = false)
        val HAND_ONLY = ModelPlan(pose = false, hand = true)

        /** Hand L/R -> hand model only; Arm/Leg/Full body -> pose only; Auto (or none) -> both. */
        fun forSelection(part: BodyPart?, autoPoseStride: Int = 1): ModelPlan = when {
            part == null || part == BodyPart.AUTO -> BOTH.copy(poseStride = autoPoseStride.coerceAtLeast(1))
            part.isHand -> HAND_ONLY
            else -> POSE_ONLY
        }
    }
}
