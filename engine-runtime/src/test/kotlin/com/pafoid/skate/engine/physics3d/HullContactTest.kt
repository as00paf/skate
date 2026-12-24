package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.hypot
import kotlin.math.tan

class HullContactTest {

    private val worlds = mutableListOf<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private val slope = tan(Math.toRadians(RAMP_DEGREES.toDouble())).toFloat()
    private val rampNormal = Vector3f(0f, 1f, -slope).normalize()
    private val rampPoints = listOf(-3f, 3f).flatMap { x ->
        listOf(Vector3f(x, 0f, 0f), Vector3f(x, 0f, 6f), Vector3f(x, 6f * slope, 6f))
    }

    private fun corners(half: Vector3f, center: Vector3f = Vector3f()) = List(8) { i ->
        Vector3f(sign(i and 1), sign(i and 2), sign(i and 4)).mul(half).add(center)
    }

    private fun sign(bit: Int) = if (bit == 0) -1f else 1f

    private fun body(type: BodyType, at: Vector3f = Vector3f(), pitch: Float = 0f) = GameObject("Body")
        .addComponent(Transform(at).also { it.rotation.x = pitch })
        .addComponent(RigidBody3D(if (type == BodyType.Dynamic) 1f else 0f, type).also { it.friction = 1f })

    private fun GameObject.raw() = requireComponent<RigidBody3D>().rawBody.orFail()

    private fun gapAtRest(world: IPhysics3D, falling: GameObject, support: (Quaternionf) -> Float): Float {
        world.add(falling)
        falling.raw().setDamping(0f, 1f)
        repeat(120) { world.step(1f / 60f) }
        val center = falling.raw().getLocation(Vector3f())
        assertTrue(center.z in 0.5f..5f, "left the ramp: $center")
        return center.dot(rampNormal) - support(falling.raw().getRotation(Quaternionf()))
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun sphereBoxAndRay_MeetAHullRampAtItsMesh(backend: PhysicsBackend) {
        val ramps = listOf(BodyType.Static, BodyType.Kinematic).flatMap { type ->
            listOf(
                "$type hull" to body(type).addComponent(CustomCollider3D(rampPoints)),
                "$type compound" to body(type).addComponent(CompoundHullCollider3D(listOf(rampPoints))),
            )
        }
        ramps.forEach { (name, ramp) ->
            val world = PhysicsBackends.create(backend).also { worlds += it }
            world.add(ramp)
            val above = Vector3f(0f, 3f * slope, 3f).fma(0.3f, rampNormal)
            val sphere = body(BodyType.Dynamic, Vector3f(above).add(1f, 0f, 0f))
                .addComponent(CapsuleCollider3D(HALF, 0f))
            val box = body(BodyType.Dynamic, Vector3f(above).add(-1f, 0f, 0f), -RAMP_DEGREES)
                .addComponent(BoxCollider3D(Vector3f(HALF)))
            val boxCorners = corners(Vector3f(HALF))
            val gaps = mapOf(
                "sphere" to gapAtRest(world, sphere) { HALF },
                "box" to gapAtRest(world, box) { q ->
                    boxCorners.maxOf { -q.transform(Vector3f(it)).dot(rampNormal) }
                },
                "ray" to world.raycast(Vector3f(0f, 5f, 3f), Vector3f(0f, -5f, 3f)).orFail().point.dot(rampNormal),
            )
            gaps.forEach { (what, gap) -> assertEquals(0f, gap, 0.01f, "$backend: $what on a $name") }
        }
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun towerOfHullCubes_StandsOnAHullFloor(backend: PhysicsBackend) {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        val floor = corners(Vector3f(5f, 0.5f, 5f), Vector3f(0f, -0.5f, 0f))
        world.add(body(BodyType.Static).addComponent(CustomCollider3D(floor)))
        val cubes = List(8) { i ->
            body(BodyType.Dynamic, Vector3f(0f, HALF + 0.05f + i * (2f * HALF + 0.09f), 0f))
                .addComponent(CompoundHullCollider3D(listOf(corners(Vector3f(HALF)))))
                .also { it.requireComponent<RigidBody3D>().friction = 0.5f; world.add(it) }
        }
        repeat(600) { world.step(1f / 60f) }
        val top = cubes.last().raw().getLocation(Vector3f())
        assertTrue(top.y > 15f * HALF - 0.1f && hypot(top.x, top.z) < 0.1f, "$backend: the top cube is at $top")
        assertTrue(cubes.all { it.raw().linearVelocity.length() < 0.01f }, "$backend: the tower still moves")
    }

    private companion object {
        const val RAMP_DEGREES = 20f
        const val HALF = 0.25f
    }
}
