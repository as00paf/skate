package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkIkCurve
import com.pafoid.skate.engine.animation.edit.SkWeightKey
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimationStateMachine
import com.pafoid.skate.engine.animation.graph.ClipMotion
import com.pafoid.skate.engine.animation.graph.StateDef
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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** ANI-32: the playing clip's IK weight curve reaches the IK constraints, whichever way the Animator plays. */
class IkClipCurveWeightTest {
    /** 2 s clip: "Left hand" weight 0 at 0 s, 1 at 1 s, 0 at 2 s. */
    private val clip = SkAnimFormat.toAnimation(SkClip(name = "reach", duration = 2f, ikCurves = listOf(
        SkIkCurve("Left hand", keys = listOf(SkWeightKey(0f, 0f), SkWeightKey(1f, 1f), SkWeightKey(2f, 0f))),
    )), "reach.skanim")

    @Test
    fun Animator_UsesTheClipItShows() {
        val animator = Animator(animations = mutableListOf(clip), isPlaying = true).apply { currentAnimation = clip; currentTime = 0.5f }
        assertEquals(0.5f, animator.ikWeight("Left hand"), 1e-5f, "selected clip at its time")
        assertEquals(1f, animator.ikWeight("Look"), "no curve: full weight")
        val asset = AnimationControllerAsset("c", "s", listOf(StateDef("s", "reach", ik = mapOf("Left hand" to 0.5f))))
        animator.stateMachine = AnimationStateMachine(asset, mapOf("reach" to ClipMotion("reach", 2f, clip.ikWeights) { _, _ -> }), 1).apply { update(1f) }
        assertEquals(0.5f, animator.ikWeight("Left hand"), 1e-5f, "controller: state 0.5 x curve 1 at 1 s")
        animator.inspectorClip = clip
        animator.inspectorTime = 1.5f
        assertEquals(0.5f, animator.ikWeight("Left hand"), 1e-5f, "the inspector's clip wins while it plays")
        animator.inspectorTime = 1f
        assertEquals(1f, animator.ikWeight("Left hand"), 1e-5f)
    }

    @Test
    fun IkSetupSystem_AppliesTheCurveToTheChainWeight() {
        val chain = IkChainDef("Left hand", IkChainKind.LIMB, listOf(HumanoidBone.LEFT_UPPER_ARM, HumanoidBone.LEFT_LOWER_ARM, HumanoidBone.LEFT_HAND), target = "Grip", rampSeconds = 0f)
        val animator = Animator(animations = mutableListOf(clip), isPlaying = true).apply { currentAnimation = clip; currentTime = 0.25f }
        val character = GameObject("A")
            .addComponent(Transform())
            .addComponent(SkeletonComponent(SkeletonPose(TestHumanoid.skeleton())))
            .addComponent(animator)
            .addComponent(IkSetup(mutableListOf(chain)))
        character.addChild(GameObject("Grip").addComponent(Transform()).addComponent(IkTarget()))
        val scene = Scene("s").also { it.addChild(character); it.isRunning = true }
        val system = IkSetupSystem().also { it.init(scene) }
        system.update(1f / 60f)
        val limb = character.getComponent<Animator>()!!.ik.twoBone.single()
        assertEquals(0.25f, limb.weight, 1e-5f)
        animator.currentTime = 1f
        system.update(1f / 60f)
        assertEquals(1f, limb.weight, 1e-5f)
    }
}
