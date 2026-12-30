package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.io.File

/** The climb and the dive-in hold the hips in place: gameplay moves the body along their baked movement. */
class ClimbOutControllerTest {
    private val james: Skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
        .loadModel("assets/Models/james.glb").skeleton.orFail()
    private val root = RootBone.resolve(james).orFail()

    private fun load(path: String): Animation {
        val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(path).orFail())
        return SkAnimFormat.toAnimation(SkAnimFormat.decode(file.readText()), file.path)
    }

    private fun machine(controller: String): Pair<Animator, AnimationStateMachine> {
        val onFoot = listOf("idle_0", "walking", "running", "jump", "falling idle", "skate riding").map { Animation(it, emptyList(), 1f, "$it.fbx") }
        val animator = Animator(animations = (onFoot + load("engine:Animations/Parkour/Mixamo/parkour_climb_up.skanim")).toMutableList()).apply { controllerPath = controller }
        assertTrue(animator.resolveController(LoggerService(), james, loadClip = ::load), controller)
        return animator to animator.stateMachine.orFail().also { it.pinRoot = root }
    }

    private fun hips(pose: Pose): Vector3f = Matrix4f(root.parentModel).mul(pose.toMatrix(root.index, Matrix4f())).getTranslation(Vector3f())

    private fun clipPose(name: String, path: String, fraction: Float) =
        Pose(james.boneCount).also { ClipMotion.of(load(path).also { a -> assertEquals(name, a.name) }, james).evaluate(AnimParameters(), fraction, it) }

    @ParameterizedTest
    @ValueSource(strings = [EngineDefaults.Animations.SKATER_CONTROLLER, HUMANOID_CONTROLLER])
    fun ClimbUp_PlaysTheClimbClip_WithTheHipsHeld(controller: String) {
        val (animator, machine) = machine(controller)
        animator.play("climb_up")
        machine.update(0.01f)
        machine.update(0.5f)
        assertEquals("climb_up", machine.currentState)
        val motion = machine.motionOf("climb_up")
        assertTrue(motion is ClipMotion && motion.name == "parkour_climb_up", "$motion")
        machine.update(2.5f) // late in the climb: the clip's own hips are 2 m up
        val clip = clipPose("parkour_climb_up", "engine:Animations/Parkour/Mixamo/parkour_climb_up.skanim", machine.normalizedTime)
        val rest = root.restModel.getTranslation(Vector3f())
        assertTrue(hips(clip).y - rest.y > 1f, "the clip climbs: ${hips(clip)}")
        assertEquals(0f, hips(machine.pose).distance(rest), 1e-3f, "held in place: gameplay lifts the body")
        val i = james.getBoneByName("LeftArm").orFail().index
        fun q(p: Pose) = Quaternionf(p.rotations[i * 4], p.rotations[i * 4 + 1], p.rotations[i * 4 + 2], p.rotations[i * 4 + 3])
        assertEquals(1f, kotlin.math.abs(q(clip).dot(q(machine.pose))), 1e-4f)
    }

    @Test
    fun ClimbUp_HeldAtItsEnd_StaysOnItsLastPose() {
        val path = "engine:Animations/Parkour/Mixamo/parkour_climb_up.skanim"
        val end = clipPose("parkour_climb_up", path, 1f)
        val justBefore = clipPose("parkour_climb_up", path, 0.999f)
        assertEquals(0f, hips(end).distance(hips(justBefore)), 0.02f, "standing on top, not hanging again")
    }

    @ParameterizedTest
    @ValueSource(strings = [EngineDefaults.Animations.SKATER_CONTROLLER, HUMANOID_CONTROLLER])
    fun DiveIn_IsHeldToo_SwimLoopsAreNot(controller: String) {
        val asset = machine(controller).second.controller
        assertEquals(setOf("swim_dive_in", "climb_up"), asset.states.filter { it.pinRoot }.map { it.name }.toSet())
        val (animator, machine) = machine(controller)
        animator.play("swim_dive_in")
        machine.update(0.01f)
        machine.update(0.4f)
        assertEquals("swim_dive_in", machine.currentState)
        assertEquals(0f, hips(machine.pose).distance(root.restModel.getTranslation(Vector3f())), 1e-3f)
    }
}
