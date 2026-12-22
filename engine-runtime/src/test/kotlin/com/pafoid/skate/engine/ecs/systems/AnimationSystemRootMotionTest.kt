package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootMotionTest
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class AnimationSystemRootMotionTest {
    private val clip = RootMotionTest.walk()
    private val skeleton = SkeletonComponent(SkeletonPose(RootMotionTest.skeleton()))
    private val animator = Animator(mutableListOf(clip), isPlaying = true).apply { currentAnimation = clip }
    private val scene = Scene("S").apply { isRunning = true }
    private val systems = SystemManager().apply {
        addSystem(AnimationSystem())
        scene.addChild(GameObject("Hero").addComponent(Transform()).addComponent(skeleton).addComponent(animator))
        loadScene(scene)
    }

    /** Half a second of the 1 s walk (2 m per cycle). */
    private fun playHalfASecond() = repeat(10) { systems.update(1f / 20f) }

    private fun hipsLocal() = skeleton.pose.localTransforms[1].getTranslation(Vector3f())

    @Test
    fun Off_ByDefault_ThePoseMoves_NothingGoesToGameplay() {
        assertEquals(RootMotionSettings(), animator.rootMotion)
        playHalfASecond()
        assertEquals(1f, hipsLocal().z, 1e-3f, "the clip plays as authored")
        assertTrue(animator.consumeRootMotion().isZero)
    }

    @Test
    fun On_ThePosePlaysInPlace_AndTheMovementGoesToGameplay() {
        animator.rootMotion = RootMotionSettings(enabled = true)
        playHalfASecond()
        val hips = hipsLocal()
        assertEquals(0f, hips.z, 1e-4f, "pinned in place")
        assertEquals(1.1f, hips.y, 1e-3f, "the bob stays (vertical is off)")
        val moved = animator.consumeRootMotion()
        assertEquals(1f, moved.translation.z, 1e-3f)
        assertTrue(animator.consumeRootMotion().isZero, "consumed")
    }

    @Test
    fun On_WithAController_TheStateMovesTheCharacter() {
        animator.useController(AnimationControllerAsset("c", "walk", listOf(StateDef("walk", "walk"))), skeleton.pose.skeleton)
        animator.rootMotion = RootMotionSettings(enabled = true)
        playHalfASecond()
        assertEquals(0f, hipsLocal().z, 1e-4f)
        assertEquals(1f, animator.consumeRootMotion().translation.z, 1e-3f)
    }

    @Test
    fun RootBoneOverride_ExtractsThatBoneInstead() {
        animator.rootMotion = RootMotionSettings(enabled = true, rootBone = "Armature")
        playHalfASecond()
        assertEquals(1f, hipsLocal().z, 1e-3f, "the hips are not the root any more: they move in the pose")
        assertTrue(animator.consumeRootMotion().isZero, "the clip does not move the armature")
    }

    @Test
    fun MoveTheObject_TheTransformWalksTheWayItFaces() {
        animator.rootMotion = RootMotionSettings(enabled = true, applyToObject = true)
        val transform = scene.children.single().requireComponent<Transform>().apply { rotation.y = 90f }
        playHalfASecond()
        assertEquals(1f, transform.translation.x, 1e-3f, "facing +X, a step forward is +X")
        assertEquals(0f, transform.translation.z, 1e-3f)
        assertTrue(animator.consumeRootMotion().isZero, "already applied to the object")
    }

    @Test
    fun MoveTheObject_FacingComesFromTheOrientation_NotTheEulerY() {
        animator.rootMotion = RootMotionSettings(enabled = true, applyToObject = true)
        val transform = checkNotNull(scene.children.single().getComponent<Transform>()) { "Hero has a Transform" }
        transform.rotation.set(180f, 0f, 180f)
        playHalfASecond()
        assertEquals(-1f, transform.translation.z, 1e-3f, "(180, 0, 180) faces -Z though its Euler Y is 0")
        assertEquals(0f, transform.translation.x, 1e-3f)
    }

    private fun turning(start: Transform): Transform {
        val clip = RootMotionTest.turn()
        val turner = Animator(mutableListOf(clip), isPlaying = true).apply {
            currentAnimation = clip
            rootMotion = RootMotionSettings(enabled = true, applyToObject = true)
        }
        val turnScene = Scene("T").apply { isRunning = true }
        val skin = SkeletonComponent(SkeletonPose(RootMotionTest.skeleton()))
        turnScene.addChild(GameObject("Turner").addComponent(start).addComponent(skin).addComponent(turner))
        SystemManager().apply {
            addSystem(AnimationSystem())
            loadScene(turnScene)
            repeat(10) { update(1f / 20f) }
        }
        return start
    }

    @Test
    fun MoveTheObject_TheTurnIsAboutWorldUp_AndKeepsTheTilt() {
        val transform = turning(Transform().apply { rotation.x = 20f })
        val tilt = Quaternionf().rotationX(Math.toRadians(20.0).toFloat())
        val expected = Quaternionf().rotationY(Math.toRadians(45.0).toFloat()).mul(tilt)
        val got = Quaternionf(transform.orientation)
        assertTrue(abs(expected.dot(got)) > 1f - 1e-5f, "expected $expected, got $got")
    }

    @Test
    fun MoveTheObject_TheShownYawKeepsGoingPast180() {
        val transform = turning(Transform().apply { rotation.y = 160f })
        assertEquals(Vector3f(0f, 205f, 0f).distance(transform.rotation), 0f, 1e-2f, "got ${transform.rotation}")
    }

    @Test
    fun Settings_AreSavedWithTheScene() {
        animator.rootMotion = RootMotionSettings(enabled = true, rootBone = "Root", vertical = true)
        val json = Serializer().json.encodeToString(Animator.serializer(), animator)
        assertEquals(animator.rootMotion, Serializer().json.decodeFromString(Animator.serializer(), json).rootMotion)
    }
}
