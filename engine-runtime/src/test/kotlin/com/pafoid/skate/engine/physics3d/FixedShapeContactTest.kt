package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.CharacterScenes.character
import com.pafoid.skate.engine.physics3d.CharacterScenes.characterObject
import com.pafoid.skate.engine.physics3d.CharacterScenes.feet
import com.pafoid.skate.engine.physics3d.CharacterScenes.walk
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

class FixedShapeContactTest {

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
    fun sphereBoxRayAndSweep_MeetARampAtItsSurface(backend: PhysicsBackend) {
        val ramps = listOf(BodyType.Static, BodyType.Kinematic).flatMap { type ->
            listOf(
                "$type hull" to body(type).addComponent(CustomCollider3D(rampPoints)),
                "$type compound" to body(type).addComponent(CompoundHullCollider3D(listOf(rampPoints))),
            )
        } + listOf(
            "mesh" to body(BodyType.Static).addComponent(mesh(rampPoints, RAMP_TRIANGLES)),
            "offset mesh" to body(BodyType.Static, Vector3f(0f, -1f, 0f))
                .addComponent(mesh(rampPoints, RAMP_TRIANGLES, Vector3f(0f, 1f, 0f))),
            "mesh beside a box" to body(BodyType.Static).addComponent(mesh(rampPoints, RAMP_TRIANGLES))
                .addComponent(BoxCollider3D(Vector3f(1f)).also { it.offset.set(20f, 0f, 0f) }),
        )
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
                "sweep" to world.shapeCast(
                    ColliderShape.Capsule(HALF, 1e-3f, 0),
                    Vector3f(above).fma(1f, rampNormal), Vector3f(above).fma(-1f, rampNormal), ALL_LAYERS, null,
                ).orFail().point.dot(rampNormal) - HALF,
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

    private fun mesh(points: List<Vector3f>, triangles: List<Int>, offset: Vector3f = Vector3f()) =
        MeshCollider3D(points, triangles, offset)

    /** A quad facing the way [u] x [v] points. */
    private fun quad(corner: Vector3f, u: Vector3f, v: Vector3f) = body(BodyType.Static).addComponent(
        mesh(
            listOf(corner, Vector3f(corner).add(u), Vector3f(corner).add(u).add(v), Vector3f(corner).add(v)),
            listOf(0, 1, 2, 0, 2, 3),
        ),
    )

    private fun meshFloor() = quad(Vector3f(-20f, 0f, -20f), Vector3f(0f, 0f, 40f), Vector3f(40f, 0f, 0f))

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun character_OnMeshes_StandsOnTheFloor_StandsUpAndStopsAtAWall(backend: PhysicsBackend) {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        world.add(meshFloor())
        world.add(quad(Vector3f(4f, -1f, -20f), Vector3f(0f, 0f, 40f), Vector3f(0f, 5f, 0f)))
        val character = world.character(characterObject(Vector3f(0f, 0.1f, 0f)))
        world.walk(character, 0f, 0f, 60)
        assertEquals(0f, character.feet().y, 0.01f, "$backend: the feet")
        assertEquals(CharacterGround.ON_GROUND, character.groundState)

        assertTrue(character.setCrouching(true))
        world.walk(character, 0f, 0f, 30)
        assertTrue(character.setCrouching(false), "$backend: the floor keeps it crouched")

        world.walk(character, 25f, 0f, 120)
        assertTrue(character.feet().x in 3.5f..4f, "$backend: a wall at 4 m stops it at ${character.feet()}")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun bouncyBall_KeepsBouncingOnAMesh(backend: PhysicsBackend) {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        world.add(meshFloor().also { it.requireComponent<RigidBody3D>().restitution = 1f })
        val ball = body(BodyType.Dynamic, Vector3f(1f, 3f + HALF, 0f)).addComponent(CapsuleCollider3D(HALF, 0f))
        ball.requireComponent<RigidBody3D>().restitution = 0.8f
        world.add(ball)
        val apexes = mutableListOf<Float>()
        var last = Float.MAX_VALUE
        var rising = false
        repeat(300) {
            world.step(1f / 60f)
            val y = ball.raw().getLocation(Vector3f()).y - HALF
            if (rising && y < last) apexes += last
            rising = y > last
            last = y
        }
        assertTrue(apexes.size >= 3 && apexes[2] > 0.6f, "$backend: bounced to $apexes from 3 m")
    }

    private companion object {
        val RAMP_TRIANGLES = listOf(0, 2, 5, 0, 5, 3)
        const val RAMP_DEGREES = 20f
        const val HALF = 0.25f
    }
}
