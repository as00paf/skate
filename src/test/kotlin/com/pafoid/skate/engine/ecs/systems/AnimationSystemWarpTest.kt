package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootMotionTest
import com.pafoid.skate.engine.animation.WarpWindow
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WarpTarget
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.cos
import kotlin.math.sin

/** ANI-47: warp windows bend the root motion so the character lands on its target when the window ends. */
class AnimationSystemWarpTest {
    /** The 1 s walk (2 m forward) with a "land" window from 0.2 s to 0.8 s: authored, the object is 1.6 m ahead at its end. */
    private val clip = RootMotionTest.walk().let { Animation(it.name, it.channels, it.duration, it.path, warpWindows = listOf(WarpWindow("land", 0.2f, 0.8f))) }
    private val skeleton = SkeletonComponent(SkeletonPose(RootMotionTest.skeleton()))
    private val animator = Animator(mutableListOf(clip), isPlaying = true).apply {
        currentAnimation = clip
        rootMotion = RootMotionSettings(enabled = true, applyToObject = true)
    }
    private val transform = Transform()
    private val scene = Scene("S").apply { isRunning = true }
    private val systems = SystemManager().apply {
        addSystem(TransformSystem())
        addSystem(AnimationSystem())
        scene.addChild(GameObject("Hero").addComponent(transform).addComponent(skeleton).addComponent(animator))
        loadScene(scene)
    }

    /** [seconds] of frames of 1/20 s. */
    private fun play(seconds: Float) = repeat(Math.round(seconds * 20f)) { systems.update(1f / 20f) }

    private fun assertAt(x: Float, z: Float, message: String = "") {
        assertEquals(x, transform.translation.x, 2e-3f, "x $message")
        assertEquals(z, transform.translation.z, 2e-3f, "z $message")
    }

    @Test
    fun NoTarget_PlaysAsAuthored() {
        play(0.8f)
        assertAt(0f, 1.6f)
        assertFalse(animator.isWarping)
    }

    @Test
    fun Target_TheWindowEndLandsOnIt_FacingItsYaw_ThenTheClipCarriesOn() {
        val yaw = Math.toRadians(20.0).toFloat()
        animator.setWarpTarget("land", Vector3f(0.2f, 0f, 1.8f), yaw)
        play(0.8f)
        assertAt(0.2f, 1.8f, "at the window's end")
        assertEquals(20f, transform.rotation.y, 0.05f)
        assertFalse(animator.lastWarpClamped)
        assertEquals(null, animator.warpTarget("land"), "used up")
        play(0.2f)
        // The last 0.4 m of the step go the way the character now faces.
        assertAt(0.2f + 0.4f * sin(yaw), 1.8f + 0.4f * cos(yaw), "after the window")
    }

    @Test
    fun FarTarget_GoesOnlyAsFarAsTheLimits_AndSaysSo() {
        animator.setWarpTarget("land", Vector3f(0f, 0f, 5f))
        play(0.8f)
        assertTrue(animator.lastWarpClamped)
        assertAt(0f, 1.6f + 0.36f, "30 % of the window's 1.2 m")
    }

    @Test
    fun Controller_TheStatesClipWarpsToo() {
        animator.useController(AnimationControllerAsset("c", "walk", listOf(StateDef("walk", "walk"))), skeleton.pose.skeleton)
        animator.setWarpTarget("land", Vector3f(-0.2f, 0f, 1.5f))
        play(0.8f)
        assertAt(-0.2f, 1.5f)
    }

    @Test
    fun SceneWarpTarget_IsWhereTheCharacterLands_OncePerWindow() {
        val marker = Transform(Vector3f(0.25f, 0f, 1.75f))
        scene.addChild(GameObject("Marker").addComponent(marker).addComponent(WarpTarget("land")))
        play(0.8f)
        assertAt(0.25f, 1.75f, "first cycle lands on the marker")
        assertTrue("land" in animator.landedWarps)
        play(1f)
        assertAt(0.25f, 1.75f + 2f, "next cycle: the marker is used up, the walk plays as authored")
    }

    @Test
    fun SceneWarpTarget_ForAnotherCharacter_IsIgnored() {
        scene.addChild(GameObject("Marker").addComponent(Transform(Vector3f(0.25f, 0f, 1.75f))).addComponent(WarpTarget("land", character = "Someone else")))
        play(0.8f)
        assertAt(0f, 1.6f)
    }
}
