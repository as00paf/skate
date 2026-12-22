package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootMotionTest
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NestedAnimationSystemsTest {
    private val scene = Scene("S").apply { isRunning = true }
    private val group = GameObject("Group").addComponent(Transform(Vector3f(10f, 0f, 0f))).also(scene::addChild)

    @Test
    fun AnimationSystem_RootMotionMovesAnObjectNestedInAMovedAndTurnedGroup() {
        group.requireComponent<Transform>().rotation.y = 90f
        val clip = RootMotionTest.walk()
        val hero = GameObject("Hero").addComponent(Transform())
            .addComponent(SkeletonComponent(SkeletonPose(RootMotionTest.skeleton())))
            .addComponent(Animator(mutableListOf(clip), isPlaying = true).apply {
                currentAnimation = clip
                rootMotion = RootMotionSettings(enabled = true, applyToObject = true)
            })
        group.addChild(hero)
        val systems = SystemManager().apply { addSystem(AnimationSystem()); loadScene(scene) }

        repeat(10) { systems.update(1f / 20f) }

        val position = hero.worldPosition
        assertEquals(11f, position.x, 1e-3f, "a step forward in the group's facing (+X)")
        assertEquals(0f, position.z, 1e-3f)
    }

    @Test
    fun CharacterAnimationSystem_DrivesAnAnimatorNestedInAGroup() {
        val animator = Animator(mutableListOf(Animation("walking", emptyList(), 1f, "walking.fbx")))
        val animation = CharacterAnimationComponent()
        group.addChild(GameObject("Walker").addComponent(animator).addComponent(animation))
        val system = CharacterAnimationSystem().also { it.init(scene) }

        animation.request(CharacterMotion("WALK", animation = "walking"))
        system.update(1f / 60f)

        assertEquals("walking", animator.currentAnimation?.name)
    }

    @Test
    fun IkSetupSystem_SolvesACharacterNestedInAGroup() {
        val bones = listOf(HumanoidBone.LEFT_UPPER_ARM, HumanoidBone.LEFT_LOWER_ARM, HumanoidBone.LEFT_HAND)
        val chain = IkChainDef("Left hand", IkChainKind.LIMB, bones, target = "Grip", rampSeconds = 0f)
        val character = GameObject("Hero").addComponent(Transform())
            .addComponent(SkeletonComponent(SkeletonPose(TestHumanoid.skeleton())))
            .addComponent(Animator())
            .addComponent(IkSetup(mutableListOf(chain)))
        val grip = GameObject("Grip").addComponent(Transform()).addComponent(IkTarget())
        grip.requireComponent<Transform>().worldMatrix.translation(Vector3f(1f, 1f, 0f))
        group.addChild(character)
        scene.addChild(grip)
        val system = IkSetupSystem().also { it.init(scene) }

        system.update(1f / 60f)

        assertEquals(Vector3f(1f, 1f, 0f), character.requireComponent<Animator>().ik.twoBone.single().target)
    }

    @Test
    fun FootIkSystem_PlantsTheFeetOfACharacterNestedInAMovedGroup() {
        val character = GameObject("Walker").addComponent(Transform())
            .addComponent(SkeletonComponent(SkeletonPose(TestHumanoid.skeleton())))
            .addComponent(Animator())
            .addComponent(FootIkComponent(rampSeconds = 0f, smoothing = 0f))
        group.addChild(character)
        val queries = object : GroundQueries {
            override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, exclude: IPhysicsBody3D?) =
                PhysicsHit(
                    null,
                    Vector3f(from.x, 0.1f, from.z),
                    Vector3f(0f, 1f, 0f),
                    (from.y - 0.1f) / (from.y - to.y),
                )

            override fun sphereCast(
                radius: Float,
                from: Vector3f,
                to: Vector3f,
                layerMask: Int,
                exclude: IPhysicsBody3D?,
            ): PhysicsHit? = null
        }
        val system = FootIkSystem(queries).also { it.init(scene) }

        repeat(3) { system.update(1f / 60f) }

        val ik = character.requireComponent<FootIkComponent>()
        assertEquals(1f, ik.appliedWeight)
        assertTrue(ik.legStates.isNotEmpty() && ik.legStates.all { it.valid }, "legs bound and grounded")
    }
}
