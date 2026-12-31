package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.requireComponent
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ParkourRunningFeetTest {
    private val course = ParkourCourse()

    @AfterAll
    fun cleanup() = course.close()

    private class Ground(val from: Float, val boxes: List<GameObject>, val height: (Float) -> Float)

    private class Foot(val y: Float, val lift: Float, val pitch: Float)

    private class Seen(
        val frame: Int, val z: Float, val speed: Float, val grounded: Boolean, val deep: Float, val feet: List<Foot>,
    ) {
        val lifted: Boolean get() = feet.any { it.lift != 0f || it.pitch != 0f }
    }

    private fun box(min: Vector3f, max: Vector3f, pitch: Float = 0f) = GameObject("Ground")
        .addComponent(
            Transform(
                Vector3f(min).add(max).mul(0.5f), Vector3f(max).sub(min).mul(0.5f), Vector3f(pitch, 0f, 0f),
            ),
        )
        .addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
        .addComponent(BoxCollider3D(Vector3f(1f)))

    private fun ramp(degrees: Float): Ground {
        val a = Math.toRadians(degrees.toDouble()).toFloat()
        val base = if (degrees < 0f) LENGTH * tan(-a) else 0f
        val middle = Vector3f(0f, base + LENGTH / 2f * tan(a), START - LENGTH / 2f)
            .sub(Vector3f(0f, cos(a), sin(a)).mul(0.25f))
        val half = Vector3f(4f, 0.25f, LENGTH / cos(a) / 2f)
        val boxes = listOf(
            box(Vector3f(-4f, base - 0.5f, START), Vector3f(4f, base, 10f)),
            box(Vector3f(middle).sub(half), Vector3f(middle).add(half), degrees),
        )
        return Ground(base, boxes) { z -> base + (START - z).coerceIn(0f, LENGTH) * tan(a) }
    }

    private fun stairs(riser: Float): Ground {
        val base = if (riser < 0f) -riser * STEPS else 0f
        fun top(i: Int) = base + riser * (i + 1)
        val boxes = (0 until STEPS).map { i ->
            val end = if (i == STEPS - 1) LANDING_END else START - (i + 1) * TREAD
            box(Vector3f(-4f, top(i) - 1f, end), Vector3f(4f, top(i), START - i * TREAD))
        } + box(Vector3f(-4f, base - 1f, START), Vector3f(4f, base, 10f))
        return Ground(base, boxes) { z ->
            if (z > START) base else top(((START - z) / TREAD).toInt().coerceAtMost(STEPS - 1))
        }
    }

    private fun run(ground: Ground, jump: Boolean = false): List<Seen> {
        val seen = ArrayList<Seen>()
        course.prepare = { scene ->
            val keep = setOf(ParkourTemplate.RUNNER, ParkourTemplate.CAMERA)
            scene.children.filter { it.name !in keep }.toList().forEach(scene::removeChild)
            ground.boxes.forEach(scene::addChild)
            scene.addChild(box(Vector3f(-8f, -1f, -90f), Vector3f(8f, 0f, -0.5f)))
        }
        course.play(Vector3f(0f, ground.from + 0.05f, 4f), FRAMES, emptyList()) { at, actions ->
            actions.set(CharacterActions.MOVE_Y, 1f)
            actions.set(CharacterActions.SPRINT, 1f)
            if (jump) actions.set(CharacterActions.JUMP, if (at.feet.z < START) 1f else 0f)
            seen += look(requireNotNull(course.engine.sceneManager.currentScene), ground, seen.size, at.feet.z)
        }
        return seen.filter { it.speed > FULL_RUN }
    }

    private fun look(scene: Scene, ground: Ground, frame: Int, z: Float): Seen {
        val runner = requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER))
        val ik = runner.requireComponent<FootIkComponent>()
        val feet = ik.legStates.map { leg ->
            val lift = requireNotNull(leg.lift).lift
            Foot(ankleOf(runner, requireNotNull(leg.resolved).endBone).y, lift.height, lift.pitch)
        }
        val grounded = runner.requireComponent<GroundStateComponent>().ground.grounded
        return Seen(frame, z, ik.speed, grounded, shoes(runner).maxOf { ground.height(it.z) - it.y }, feet)
    }

    private class ShoeVertex(val rest: Vector3f, val joints: List<Pair<Int, Float>>)

    private val meshes by lazy {
        AssimpLoader(mockk(relaxed = true), RepoSkaterAssets.keepingVao()).loadModel("assets/Models/jimbo.glb").mesh
    }

    private lateinit var soles: List<ShoeVertex>

    private fun solesOf(skeleton: Skeleton): List<ShoeVertex> {
        val shoe = skeleton.getAllBones().filter { HumanoidBone.fromName(it.name) in SHOE }.map { it.index }
        return meshes.flatMap { part ->
            (0 until part.vertices.size / 3).map { v ->
                val slots = (4 * v until 4 * v + 4).filter { part.weights[it] > 0f }
                val rest = Vector3f(part.vertices[3 * v], part.vertices[3 * v + 1], part.vertices[3 * v + 2])
                ShoeVertex(rest, slots.map { part.joints[it] to part.weights[it] })
            }
        }.filter { vertex -> vertex.rest.y < SOLE_REST_HEIGHT && vertex.joints.any { it.first in shoe } }
    }

    private fun ankleOf(runner: GameObject, bone: String): Vector3f {
        val pose = runner.requireComponent<SkeletonComponent>().pose
        val index = requireNotNull(pose.skeleton.getBoneByName(bone)).index
        val ankle = pose.globalTransforms[index].getTranslation(Vector3f())
        return runner.requireComponent<Transform>().worldMatrix.transformPosition(ankle)
    }

    private fun shoes(runner: GameObject): List<Vector3f> {
        val skeleton = runner.requireComponent<SkeletonComponent>()
        val world = runner.requireComponent<Transform>().worldMatrix
        if (!::soles.isInitialized) soles = solesOf(skeleton.pose.skeleton)
        return soles.map { vertex ->
            val p = Vector3f()
            vertex.joints.forEach { (bone, weight) ->
                p.add(skeleton.matrixPalette[bone].transformPosition(Vector3f(vertex.rest)).mul(weight))
            }
            world.transformPosition(p)
        }
    }

    private fun pops(frames: List<Seen>): Float {
        val steps = frames.zipWithNext().filter { (a, b) -> b.frame == a.frame + 1 }
        return steps.flatMap { (a, b) -> a.feet.zip(b.feet) }.maxOf { (from, to) ->
            abs(to.y - from.y) - abs((to.y - to.lift) - (from.y - from.lift))
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["up 15", "up 35", "down 15", "down 35", "stairs up", "stairs down"])
    fun RunningFeet_StayOutOfTheGround(course: String) {
        val ground = when (course) {
            "up 15" -> ramp(15f)
            "up 35" -> ramp(35f)
            "down 15" -> ramp(-15f)
            "down 35" -> ramp(-35f)
            "stairs up" -> stairs(0.15f)
            else -> stairs(-0.15f)
        }
        val frames = run(ground)
        val worst = frames.maxBy { it.deep }
        assertTrue(frames.any { it.lifted } && frames.last().z < START - 6f, "ran to ${frames.last().z}")
        assertTrue(worst.deep <= 0.01f, "$course: ${worst.deep} m deep at z ${worst.z}")
        assertTrue(pops(frames) < 0.07f, "$course: a foot pops by ${pops(frames)} m")
    }

    @Test
    fun RunningFeet_OnFlatGroundAndInTheAir_PlayTheClip() {
        for (jump in listOf(false, true)) {
            val frames = run(ramp(0f), jump).drop(SPEEDING_UP)
            assertEquals(jump, frames.count { !it.grounded } > 20)
            assertEquals(emptyList<Float>(), frames.filter { it.lifted }.map { it.z }, "jump $jump")
        }
    }

    private companion object {
        const val START = -4f
        const val FRAMES = 170
        const val FULL_RUN = 6f
        const val SPEEDING_UP = 10
        const val LENGTH = 9f
        const val TREAD = 0.3f
        const val STEPS = 20
        const val LANDING_END = -60f
        const val SOLE_REST_HEIGHT = 0.03f
        val SHOE = setOf(
            HumanoidBone.LEFT_FOOT, HumanoidBone.LEFT_TOES, HumanoidBone.RIGHT_FOOT, HumanoidBone.RIGHT_TOES,
        )
    }
}
