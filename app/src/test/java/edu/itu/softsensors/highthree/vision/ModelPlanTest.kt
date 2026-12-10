package edu.itu.softsensors.highthree.vision

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelPlanTest {
    @Test fun planPerSelection() {
        assertEquals(ModelPlan.HAND_ONLY, ModelPlan.forSelection(BodyPart.HAND_L))
        assertEquals(ModelPlan.HAND_ONLY, ModelPlan.forSelection(BodyPart.HAND_R))
        for (p in listOf(BodyPart.ARM_L, BodyPart.ARM_R, BodyPart.LEG_L, BodyPart.LEG_R, BodyPart.FULL_BODY)) {
            assertEquals(p.name, ModelPlan.POSE_ONLY, ModelPlan.forSelection(p))
        }
        assertEquals(ModelPlan.BOTH, ModelPlan.forSelection(BodyPart.AUTO))
        assertEquals(ModelPlan.BOTH, ModelPlan.forSelection(null))
    }

    @Test fun autoStride() {
        val p = ModelPlan.forSelection(BodyPart.AUTO, autoPoseStride = 2)
        assertEquals(2, p.poseStride)
        assertEquals("pose/2+hand", p.label)
        assertEquals(1, ModelPlan.forSelection(BodyPart.AUTO, autoPoseStride = 0).poseStride)
        assertEquals(1, ModelPlan.forSelection(BodyPart.ARM_L, autoPoseStride = 2).poseStride)
    }
}
