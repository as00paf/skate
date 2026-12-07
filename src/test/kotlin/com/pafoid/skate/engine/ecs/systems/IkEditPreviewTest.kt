package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** ANI-31: with IK preview on, edit mode solves IK, so moving a target bends the limb without Play; off restores the pose. */
class IkEditPreviewTest {
    private val leg = IkChainDef("Left foot", IkChainKind.LIMB, listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_LOWER_LEG, HumanoidBone.LEFT_FOOT), target = "Foot target", rampSeconds = 0f)
    private val setup = IkSetup(mutableListOf(leg))
    private val skeleton = SkeletonComponent(SkeletonPose(TestHumanoid.skeleton()))
    private val target = GameObject("Foot target").addComponent(Transform(translation = Vector3f(0.1f, 0.4f, 0.3f))).addComponent(IkTarget())
    private val scene = Scene("s").apply {
        addChild(GameObject("Hero").addComponent(Transform()).addComponent(skeleton).addComponent(Animator()).addComponent(setup).also { it.addChild(target) })
    }
    private val systems = SystemManager().apply {
        addSystem(TransformSystem()); addSystem(IkSetupSystem()); addSystem(AnimationSystem())
        loadScene(scene)
    }

    private fun footY(): Float {
        val index = skeleton.pose.skeleton.getBoneByName("mixamorig:LeftFoot")!!.index
        return skeleton.pose.globalTransforms[index].getTranslation(Vector3f()).y
    }

    @Test
    fun Preview_SolvesInEditMode_FollowsTheTarget_AndOffRestoresThePose() {
        systems.update(1f / 60f)
        assertTrue(setup.gameObject!!.getComponent<Animator>()!!.ik.twoBone.isEmpty(), "no IK in edit mode without preview")

        setup.preview = true
        systems.update(1f / 60f)
        assertEquals(0.4f, footY(), 0.02f, "the foot reaches the target without Play")
        target.getComponent<Transform>()!!.translation.y = 0.6f
        // Transforms update in LATE_UPDATE, after the solve: the target's new world position is used the next frame.
        repeat(2) { systems.update(1f / 60f) }
        assertEquals(0.6f, footY(), 0.02f, "and follows it when it moves")

        setup.preview = false
        systems.update(1f / 60f)
        assertTrue(setup.gameObject!!.getComponent<Animator>()!!.ik.twoBone.isEmpty())
        assertEquals(0.05f, footY(), 1e-4f, "bind pose again")
    }
}
