package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.RootAxes
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.io.File

class PinRootSystemTest {
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
        .loadModel("assets/Models/james.glb").skeleton.orFail()

    private fun skaterAnimator() = Animator(
        listOf("idle_0", "walking", "running", "jump", "falling idle", "skate riding")
            .map { Animation(it, emptyList(), 1f, "$it.fbx") }.toMutableList(),
    ).apply { controllerPath = EngineDefaults.Animations.SKATER_CONTROLLER }

    private fun load(path: String): Animation {
        val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(path).orFail())
        return SkAnimFormat.toAnimation(SkAnimFormat.decode(file.readText()), file.path)
    }

    @Test
    fun Skater_ClimbOut_HipsStayOnTheBody() {
        val scene = Scene("Climb").apply { isRunning = true }
        val animator = skaterAnimator()
        val go = GameObject("Skater").addComponent(Transform()).addComponent(SkeletonComponent(SkeletonPose(james))).addComponent(animator).also(scene::addChild)
        val system = AnimationSystem().also { it.init(scene) }
        assertFalse(animator.rootMotion.enabled, "the skater's Animator has no root motion")
        assert(animator.resolveController(LoggerService(), james, loadClip = ::load))
        animator.play("climb_up")
        val root = RootBone.resolve(james).orFail()
        val rest = root.restModel.getTranslation(Vector3f())
        val pose = go.requireComponent<SkeletonComponent>().pose
        repeat(200) {
            system.update(1f / 60f)
            if (it > 20) assertEquals(0f, pose.globalTransforms[root.index].getTranslation(Vector3f()).distance(rest), 0.01f, "frame $it")
        }
        assertEquals("climb_up", animator.stateMachine.orFail().currentState)
    }

    @Test
    fun AMoveThatTimesItsClip_IsPosedAtThatTime_WithoutTheBodysMovement_ThroughTheFadeOut() {
        val scene = Scene("Climb").apply { isRunning = true }
        val climb = load("engine:Animations/Parkour/Mixamo/parkour_climb_up.skanim")
        val hang = load("engine:Animations/Parkour/Mixamo/parkour_hang.skanim")
        val animator = Animator(animations = mutableListOf(climb, hang))
        val go = GameObject("Runner").addComponent(Transform()).addComponent(SkeletonComponent(SkeletonPose(james)))
            .addComponent(animator).also(scene::addChild)
        val system = AnimationSystem().also { it.init(scene) }
        val root = RootBone.resolve(james).orFail()
        val rest = root.restModel.getTranslation(Vector3f())
        val pose = go.requireComponent<SkeletonComponent>().pose
        val animation = CharacterAnimationComponent()
        fun frame(motion: CharacterMotion): Vector3f {
            animation.request(motion)
            CharacterAnimationDriver.apply(animation, animator)
            system.update(1f / 60f)
            return pose.globalTransforms[root.index].getTranslation(Vector3f())
        }
        val path = RootAxes(up = true, forward = true)
        for (i in 0..30) {
            val time = climb.duration * i / 31f
            val move = CharacterMotion("CLIMB_UP", animation = "climb_up", animationTime = time, bodyMoves = path)
            val hips = frame(move)
            assertEquals(time, animator.currentTime)
            assertEquals(rest.y, hips.y, 0.01f, "at $time")
            assertEquals(rest.z, hips.z, 0.01f, "at $time")
        }
        repeat(20) {
            val hips = frame(CharacterMotion("HANG", animation = "hang"))
            assertEquals(rest.y, hips.y, 0.05f, "$it frames into the fade")
            assertEquals(rest.z, hips.z, 0.05f, "$it frames into the fade")
        }
        assertEquals(20f / 60f, animator.currentTime, 1e-3f, "the next clip plays by itself")
    }

    @Test
    fun AControllerState_IsPosedAtTheTimeOfTheMove() {
        val scene = Scene("Climb").apply { isRunning = true }
        val animator = skaterAnimator()
        GameObject("Skater").addComponent(Transform()).addComponent(SkeletonComponent(SkeletonPose(james)))
            .addComponent(animator).also(scene::addChild)
        val system = AnimationSystem().also { it.init(scene) }
        assert(animator.resolveController(LoggerService(), james, loadClip = ::load))
        val machine = animator.stateMachine.orFail()
        val animation = CharacterAnimationComponent()
        val clip = machine.motionOf("climb_up").duration(machine.parameters)
        repeat(42) {
            val time = clip * it / 42f
            animation.request(CharacterMotion("CLIMB_UP", animation = "climb_up", animationTime = time))
            CharacterAnimationDriver.apply(animation, animator)
            system.update(1f / 60f)
        }
        assertEquals("climb_up", machine.currentState)
        assertEquals(41f / 42f, machine.normalizedTime, 0.01f, "a 0.7 s climb shows the whole clip")
    }
}
