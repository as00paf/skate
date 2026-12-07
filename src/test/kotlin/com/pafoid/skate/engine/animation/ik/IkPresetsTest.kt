package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** ANI-31: one-click chain presets and where "Create target here" puts a new target. */
class IkPresetsTest {
    private val skeleton = TestHumanoid.skeleton()

    @Test
    fun Presets_ResolveOnAHumanoidRig_AndAreRecognised() {
        for (preset in IkPreset.entries) {
            val problems = preset.chains.map { IkChains.resolve(it, skeleton) }.filterIsInstance<ResolvedChain.Problem>()
            assertTrue(problems.isEmpty(), "$preset: $problems")
            assertEquals(preset.chains.size, preset.chains.map { it.name }.toSet().size, "$preset: unique chain names")
            assertEquals(preset, matchingIkPreset(preset.chains))
        }
        assertNull(matchingIkPreset(IkPreset.SKATER.chains.drop(1)), "edited chains are custom")
        assertEquals(listOf("front foot", "back foot"), IkPreset.SKATER.chains.take(2).map { it.target })
        assertEquals(listOf("grab", "rail", "landing"), IkPreset.SKATER.chains.drop(2).map { it.goal })
    }

    @Test
    fun Placement_LimbTargetSitsOnTheEndBone_LookTargetOneMetreAlongItsAxis() {
        val pose = SkeletonPose(skeleton)
        val foot = placeIkTarget(IkPreset.HUMANOID_WALKER.chains[0], pose)!!
        assertEquals(0.1f, foot.translation.x, 1e-5f)
        assertEquals(0.05f, foot.translation.y, 1e-5f)
        assertEquals(0f, foot.translation.z, 1e-5f)
        assertEquals(0f, foot.rotationDegrees.length(), 1e-4f, "bind pose: no rotation")

        val look = placeIkTarget(IkPreset.HUMANOID_WALKER.chains[2], pose)!!
        assertEquals(1.59f, look.translation.y, 1e-4f)
        assertEquals(LOOK_TARGET_DISTANCE, look.translation.z, 1e-5f)
    }

    @Test
    fun Placement_KeepsTheBoneRotation_AndRefusesChainsOffTheRig() {
        val pose = SkeletonPose(skeleton)
        val hand = skeleton.getBoneByName("mixamorig:LeftHand")!!.index
        pose.localTransforms[hand].rotateY(Math.toRadians(30.0).toFloat())
        val arm = IkChainDef("Hand", IkChainKind.LIMB, listOf(HumanoidBone.LEFT_UPPER_ARM, HumanoidBone.LEFT_LOWER_ARM, HumanoidBone.LEFT_HAND))
        assertEquals(30f, placeIkTarget(arm, pose)!!.rotationDegrees.y, 1e-3f)
        assertNull(placeIkTarget(IkChainDef("None", boneNames = listOf("a", "b", "c")), pose))
    }
}
