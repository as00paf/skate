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
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** ANI-45 with the bundled James model and walk clip (the showcase's root motion characters). */
class RootMotionRealAssetsTest {
    private val skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel(JAMES).skeleton!!
    private val walk = AnimationLoader().loadAnimations(WALKING)[0]
    private val root = RootBone.resolve(skeleton)

    @Test
    fun TheWalkMovesItsHipsForward_OneCycleIsAFewSteps() {
        assertNotNull(root, "James has hips")
        val track = RootTrack.of(walk, root!!.name)
        assertNotNull(track, "the walk animates ${root.name}")
        val cycle = RootMotion.extract(track!!, root, RootMotionSettings(enabled = true), 0f, walk.duration, true, RootDelta())
        val forward = abs(cycle.translation.z)
        val speed = forward / walk.duration
        assertTrue(speed in 0.5f..3f && forward > 4f * abs(cycle.translation.x), "a walking speed (m/s: $speed), mostly forward; metres: ${cycle.translation}")
        assertEquals(0f, cycle.yaw, 0.2f, "a straight walk barely turns")
    }

    @Test
    fun SpineAsTheRoot_TheWalkDoesNotMoveIt() {
        val spine = RootBone.resolve(skeleton, "Spine")
        assertNotNull(spine, "James has a Spine bone (the testing doc picks it)")
        val track = RootTrack.of(walk, spine!!.name)!!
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
        val r = root!!
        val hips = Matrix4f(r.parentModel).mul(pose.pose.localTransforms[r.index]).getTranslation(Vector3f())
        val rest = Matrix4f(r.parentModel).mul(r.bindLocal).getTranslation(Vector3f())
        assertEquals(rest.x, hips.x, 1e-3f)
        assertEquals(rest.z, hips.z, 1e-3f)
        assertTrue(abs(transform.translation.z) in 0.5f..3f, "one second of walking moves the object a walking distance: ${transform.translation}")
    }

    companion object {
        const val JAMES = "assets/Models/james.glb"
        const val WALKING = "assets/Animations/walking.fbx"
    }
}
