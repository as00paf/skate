package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.graph.HUMANOID_CONTROLLER
import com.pafoid.skate.engine.animation.ik.CarryArm
import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class CarryArmSystemTest {
    private val dt = 1f / 60f
    private val james =
        AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
            .loadModel("assets/Models/james.glb").skeleton.orFail()
    private val scene = Scene("Carry").apply { isRunning = true }
    private val rider = MountRiderComponent()
    private val animator = Animator()
    private val character = GameObject("Carrier")
        .addComponent(Transform())
        .addComponent(SkeletonComponent(SkeletonPose(james)))
        .addComponent(animator)
        .addComponent(rider)
        .also(scene::addChild)
    private val animation = AnimationSystem().also { it.init(scene) }

    private fun frames(n: Int) = repeat(n) { animation.update(dt) }
    private val pose get() = character.requireComponent<SkeletonComponent>().pose

    /** From the palm to where it hangs beside the hip, give or take the arm's swing. */
    private fun gripGap(): Float {
        val palm = CarryArm.palm(james, pose.globalTransforms, CarrySide.RIGHT).orFail().position
        return palm.distance(CarryArm.target(james, pose.localTransforms, CarrySide.RIGHT).orFail().position)
    }

    @Test
    fun Walking_CarriedMount_RightHandOnTheGrip_FadesInAndOut() {
        animator.play(AnimationLoader().loadAnimations("assets/Animations/walking.fbx")[0], 0f)
        frames(5)
        val free = gripGap()
        assertTrue(free > SWING, "walking, nothing carried: the arm swings ($free m off the grip)")

        rider.carried = true
        frames(1)
        assertTrue(animator.carryWeight in 0.01f..0.2f, "fading in: ${animator.carryWeight}")
        for (i in 0 until 40) {
            frames(1)
            if (i >= 15) assertEquals(0f, gripGap(), SWING, "frame $i")
        }

        rider.carried = false
        frames(20)
        assertEquals(0f, animator.carryWeight)
        assertTrue(gripGap() > SWING, "put down: the arm swings again")
    }

    @Test
    fun Swimming_CarriedMount_RightHandOnTheGrip() {
        animator.animations += listOf("idle_0", "walking", "running", "jump", "falling idle").map { Animation(it, emptyList(), 1f, "$it.fbx") }
        animator.controllerPath = HUMANOID_CONTROLLER
        assertTrue(animator.resolveController(LoggerService(), james, loadClip = { path ->
            val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(path).orFail())
            SkAnimFormat.toAnimation(SkAnimFormat.decode(file.readText()), file.path)
        }))
        val machine = animator.stateMachine.orFail()
        machine.parameters.setFloat("swimSpeed", 1f)
        machine.parameters.setFloat("swimPitch", -40f)
        animator.play("swim_under")
        rider.carried = true
        frames(60)
        assertEquals("swim_under", machine.currentState)
        for (i in 0 until 60) {
            frames(1)
            assertEquals(0f, gripGap(), SWING, "frame $i")
        }
    }

    @Test
    fun OtherSocket_NoArmPose() {
        animator.play(AnimationLoader().loadAnimations("assets/Animations/walking.fbx")[0], 0f)
        rider.carrySocket = "back"
        rider.carried = true
        frames(30)
        assertEquals(0f, animator.carryWeight)
    }

    private companion object {
        /** Metres. */
        const val SWING = 0.11f
    }
}
