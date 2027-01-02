package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.gait.GaitRigs
import com.pafoid.skate.engine.gameplay.gait.StrideFit
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ik.FootIkLegs
import com.pafoid.skate.engine.gameplay.ik.LegIk
import com.pafoid.skate.engine.gameplay.ik.Sole
import com.pafoid.skate.engine.gameplay.ik.SolePoint
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class FootContactSystemTest {
    private class Foot(val left: Boolean, val sole: Sole) {
        val points = List(sole.count) { SolePoint() }
        val middle get() = Vector3f(points.first().at).lerp(points.last().at, 0.5f).setComponent(1, 0f)
        var lifted = false
        var steps = mutableListOf<Step>()
    }

    /** From touching down to leaving; [at] is where the foot was flattest. */
    private class Step(val frame: Int, val left: Boolean) {
        var flat = Float.MAX_VALUE
        var at = Vector3f()
    }

    private val skeleton = GaitRigs.rig(EngineDefaults.Models.JIMBO)
    private val writer = TrailWriterComponent(feet = true)
    private val body = FakeBodyHandle(Vector3f(), mass = 70f)
    private val jimbo = GameObject("Jimbo").addComponent(Transform()).addComponent(writer)
        .addComponent(RigidBody3D(70f).apply { rawBody = body })
        .addComponent(SkeletonComponent(SkeletonPose(skeleton)))
        .addComponent(GroundStateComponent().apply {
            ground = GroundInfo(found = true, distance = 0f, grounded = true, walkable = true)
        })
    private val system = FootContactSystem().also { it.init(Scene("walk").apply { addChild(jimbo) }) }

    @ParameterizedTest
    @CsvSource("walk, 1.2", "walk, 2.5", "run, 5.5", "run, 8")
    fun Jimbo_LeavesOnePrintPerStep_UnderTheFootThatLanded(name: String, speed: Float) {
        val path = if (name == "walk") EngineDefaults.Animations.WALKING else EngineDefaults.Animations.RUNNING
        val clip = StrideFit.of(GaitRigs.clip(path), skeleton, speed).orFail().clip
        val pose = jimbo.requireComponent<SkeletonComponent>().pose
        val world = jimbo.requireComponent<Transform>().worldMatrix
        val feet = LegIk.humanoid().mapIndexed { i, leg ->
            Foot(i == 0, Sole(skeleton, FootIkLegs.resolve(leg, skeleton).orFail()))
        }
        body.linearVelocity = Vector3f(0f, 0f, speed)
        val printed = mutableListOf<Int>()
        for (frame in 1..FRAMES) {
            clip.update(frame * DT % clip.duration, skeleton)
            pose.localTransforms.forEachIndexed { i, local -> local.set(skeleton.bones[i].orFail().localTransform) }
            world.translation(0f, 0f, speed * frame * DT)
            system.update(DT)
            while (printed.size < writer.pending.size) printed += frame
            feet.forEach { watch(it, pose, world, frame) }
        }
        val steps = feet.flatMap { it.steps }.filter { it.frame in STARTED..FRAMES - STARTED }.sortedBy { it.frame }
        val walked = steps.first().frame - APART..steps.last().frame + APART
        val prints = writer.pending.zip(printed).filter { it.second in walked }.map { it.first }
        assertTrue(steps.size >= 6, "$name: ${steps.size} steps")
        assertEquals(steps.size, prints.size, "one print per step")
        assertTrue(steps.zipWithNext().all { (a, b) -> a.left != b.left }, "left and right in turn")
        steps.zip(prints).forEach { (step, print) ->
            val at = Vector3f((print.ax + print.bx) / 2f, 0f, (print.az + print.bz) / 2f)
            val off = at.distance(step.at)
            assertTrue(off < 0.05f, "$name $speed: the print is $off m from the foot")
        }
    }

    private fun watch(foot: Foot, pose: SkeletonPose, world: Matrix4f, frame: Int) {
        foot.sole.place(IkPass.parentsOf(skeleton), pose.localTransforms, world, foot.points)
        val lowest = foot.points.minOf { it.at.y }
        if (foot.lifted && lowest < ON_GROUND) foot.steps += Step(frame, foot.left)
        foot.lifted = if (foot.lifted) lowest >= ON_GROUND else lowest > OFF_GROUND
        val flat = foot.points.maxOf { it.at.y }
        val step = foot.steps.lastOrNull()?.takeIf { !foot.lifted && flat < it.flat } ?: return
        step.flat = flat
        step.at = foot.middle
    }

    private companion object {
        const val DT = 1f / 60f
        const val FRAMES = 300
        const val STARTED = 20

        /** Frames that the print may come before or after the sole is down: less than half a step. */
        const val APART = 5
        const val ON_GROUND = 0.015f
        const val OFF_GROUND = 0.03f
    }
}
