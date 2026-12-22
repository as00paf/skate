package com.pafoid.skate.engine.animation

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class RootMotionRealAssetsTest {
    private val skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel(JAMES).skeleton.orFail()
    private val walk = AnimationLoader().loadAnimations(WALKING)[0]
    private val root = RootBone.resolve(skeleton)

    @Test
    fun TheWalkMovesItsHipsForward_OneCycleIsAFewSteps() {
        assertNotNull(root, "James has hips")
        val track = RootTrack.of(walk, root.orFail().name)
        assertNotNull(track, "the walk animates ${root.name}")
        val cycle = RootMotion.extract(
            track.orFail(),
            root,
            RootMotionSettings(enabled = true),
            0f,
            walk.duration,
            true,
            RootDelta(),
        )
        val forward = abs(cycle.translation.z)
        val speed = forward / walk.duration
        assertTrue(speed in 0.5f..3f && forward > 4f * abs(cycle.translation.x), "a walking speed (m/s: $speed), mostly forward; metres: ${cycle.translation}")
        assertEquals(0f, cycle.yaw, 0.2f, "a straight walk barely turns")
    }

    @Test
    fun SpineAsTheRoot_TheWalkDoesNotMoveIt() {
        val spine = RootBone.resolve(skeleton, "Spine")
        assertNotNull(spine, "James has a Spine bone (the testing doc picks it)")
        val track = RootTrack.of(walk, spine.orFail().name).orFail()
        val cycle = RootMotion.extract(track, spine, RootMotionSettings(enabled = true), 0f, walk.duration, true, RootDelta())
        assertTrue(cycle.translation.length() < 0.05f, "the spine only follows the hips: ${cycle.translation}")
    }

    @Test
    fun InTheAnimationSystem_TheHipsStayOnTheSpot_TheObjectWalks() {
        val pose = SkeletonComponent(SkeletonPose(skeleton))
        val animator = Animator(mutableListOf(walk), isPlaying = true).apply {
            currentAnimation = walk
            rootMotion = RootMotionSettings(enabled = true, applyToObject = true)
        }
        val transform = Transform()
        val scene = Scene("S").apply { isRunning = true }
        SystemManager().apply {
            addSystem(AnimationSystem())
            scene.addChild(GameObject("James").addComponent(transform).addComponent(pose).addComponent(animator))
            loadScene(scene)
            repeat(30) { update(1f / 30f) }
        }
        val r = root.orFail()
        val hips = Matrix4f(r.parentModel).mul(pose.pose.localTransforms[r.index]).getTranslation(Vector3f())
        val rest = Matrix4f(r.parentModel).mul(r.bindLocal).getTranslation(Vector3f())
        assertEquals(rest.x, hips.x, 1e-3f)
        assertEquals(rest.z, hips.z, 1e-3f)
        assertTrue(abs(transform.translation.z) in 0.5f..3f, "one second of walking moves the object a walking distance: ${transform.translation}")
    }

    @Test
    fun BakedSkanimCopy_MovesItsHipsLikeTheWalk_AndWarpsOntoATarget() {
        val clip = com.pafoid.skate.templates.showcase.ShowcaseClips.warpClip(walk, skeleton)
        val baked = com.pafoid.skate.engine.animation.edit.SkAnimFormat.toAnimation(clip, "w.skanim")
        val r = root.orFail()
        val settings = RootMotionSettings(enabled = true)
        val original = RootMotion.extract(
            RootTrack.of(walk, r.name).orFail(),
            r,
            settings,
            0f,
            walk.duration,
            false,
            RootDelta(),
        )
        val copy = RootMotion.extract(
            RootTrack.of(baked, r.name).orFail(),
            r,
            settings,
            0f,
            baked.duration,
            false,
            RootDelta(),
        )
        assertEquals(original.translation.x, copy.translation.x, 0.02f, "$original vs $copy")
        assertEquals(original.translation.z, copy.translation.z, 0.02f, "$original vs $copy")
        assertEquals(listOf(com.pafoid.skate.templates.showcase.FeatureShowcase.WARP_WINDOW), baked.warpWindows.map { it.name })

        val pose = SkeletonComponent(SkeletonPose(skeleton))
        val animator = Animator(mutableListOf(baked), isPlaying = true).apply {
            currentAnimation = baked
            rootMotion = RootMotionSettings(enabled = true, applyToObject = true)
        }
        val window = baked.warpWindows[0]
        val authoredEnd = Vector3f().also { walk.rootOffsets.orFail().sampleVector3f(window.end, it) }
        val target = Vector3f(authoredEnd.x, 0f, authoredEnd.z).add(0.15f, 0f, 0.1f)
        animator.setWarpTarget(window.name, target)
        val transform = Transform()
        val scene = Scene("S").apply { isRunning = true }
        SystemManager().apply {
            addSystem(AnimationSystem())
            scene.addChild(GameObject("James").addComponent(transform).addComponent(pose).addComponent(animator))
            loadScene(scene)
            var t = 0f
            while (t < window.end - 1e-4f) { val dt = minOf(1f / 30f, window.end - t); update(dt); t += dt }
        }
        assertEquals(target.x, transform.translation.x, 0.03f, "lands on the target: ${transform.translation} vs $target")
        assertEquals(target.z, transform.translation.z, 0.03f, "lands on the target: ${transform.translation} vs $target")
    }

    companion object {
        const val JAMES = "assets/Models/james.glb"
        const val WALKING = "assets/Animations/walking.fbx"
    }
}
