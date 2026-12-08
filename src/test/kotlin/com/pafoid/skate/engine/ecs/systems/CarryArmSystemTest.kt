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
import com.pafoid.skate.engine.getComponent
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * ANI-54 (GPL-29 §6B): through [AnimationSystem], a character carrying its mount ([MountRiderComponent.carried], set
 * by gameplay) holds it with the right arm, walking (a plain clip) and swimming (the humanoid controller); it fades in,
 * and out again when the mount is put down.
 */
class CarryArmSystemTest {
    private val dt = 1f / 60f
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!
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
    private val pose get() = character.getComponent<SkeletonComponent>()!!.pose
    private fun hand(name: String) = pose.globalTransforms[james.getBoneByName(name)!!.index].getTranslation(Vector3f())
    private fun gripGap() = hand("RightHand").distance(CarryArm.grip(james, pose.localTransforms, CarrySide.RIGHT)!!)

    @Test
    fun Walking_CarriedMount_RightHandOnTheGrip_FadesInAndOut() {
        animator.play(AnimationLoader().loadAnimations("assets/Animations/walking.fbx")[0], 0f)
        frames(5)
        val free = gripGap()
        assertTrue(free > 0.05f, "walking, nothing carried: the arm swings ($free m off the grip)")

        rider.carried = true
        frames(1)
        assertTrue(animator.carryWeight in 0.01f..0.2f, "fading in: ${animator.carryWeight}")
        for (i in 0 until 40) {
            frames(1)
            if (i >= 15) assertEquals(0f, gripGap(), 0.02f, "frame $i")
        }

        rider.carried = false
        frames(20)
        assertEquals(0f, animator.carryWeight)
        assertTrue(gripGap() > 0.02f, "put down: the arm swings again")
    }

    @Test
    fun Swimming_CarriedMount_RightHandOnTheGrip() {
        animator.animations += listOf("idle_0", "walking", "running", "jump", "falling idle").map { Animation(it, emptyList(), 1f, "$it.fbx") }
        animator.controllerPath = HUMANOID_CONTROLLER
        assertTrue(animator.resolveController(LoggerService(), james, loadClip = { path ->
            val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(path)!!)
            SkAnimFormat.toAnimation(SkAnimFormat.decode(file.readText()), file.path)
        }))
        val machine = animator.stateMachine!!
        machine.parameters.setFloat("swimSpeed", 1f)
        machine.parameters.setFloat("swimPitch", -40f)
        animator.play("swim_under")
        rider.carried = true
        frames(60)
        assertEquals("swim_under", machine.currentState)
        for (i in 0 until 60) {
            frames(1)
            assertEquals(0f, gripGap(), 0.02f, "frame $i")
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
}
