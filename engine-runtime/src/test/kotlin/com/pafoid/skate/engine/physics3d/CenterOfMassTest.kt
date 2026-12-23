package com.pafoid.skate.engine.physics3d

import com.jme3.bullet.collision.shapes.BoxCollisionShape
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.physics3d.bullet.BulletRigidBodyHandle
import com.pafoid.skate.engine.physics3d.constraints.HingeConstraint3D
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.PI

class CenterOfMassTest {
    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun world(backend: PhysicsBackend, gravity: Float = 0f) =
        PhysicsBackends.create(backend).also { worlds += it; it.setGravity(Vector3f(0f, gravity, 0f)) }

    private fun box(at: Vector3f, center: Vector3f, collider: BoxCollider3D = BoxCollider3D(Vector3f(0.5f))) =
        GameObject("Box").apply {
            addComponent(Transform(at))
            addComponent(RigidBody3D(2f).also { it.centerOfMass.set(center) })
            addComponent(collider)
        }

    private fun IPhysics3D.spawn(go: GameObject): IRigidBodyHandle {
        add(go)
        return go.requireComponent<RigidBody3D>().rawBody.orFail()
    }

    private fun IRigidBodyHandle.center() = getCenterOfMassLocation(Vector3f())

    private fun IRigidBodyHandle.at() = getLocation(Vector3f())

    private fun assertNear(expected: Vector3f, actual: Vector3f, tolerance: Float, what: String) =
        assertTrue(expected.distance(actual) < tolerance, "$what: expected $expected, got $actual")

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun SpinningBody_TurnsAboutItsCentreOfMass_WhileItsLocationStaysTheOrigin(backend: PhysicsBackend) {
        val world = world(backend)
        val body = world.spawn(box(Vector3f(1f, 2f, 3f), Vector3f(0f, -0.4f, 0f)))
        assertNear(Vector3f(1f, 2f, 3f), body.at(), 1e-5f, "$backend: placed by its origin")
        body.angularVelocity = Vector3f(0f, 0f, PI.toFloat())

        repeat(30) { world.step(1f / 60f) }

        assertNear(Vector3f(1f, 1.6f, 3f), body.center(), 0.01f, "$backend: the centre stays")
        assertNear(Vector3f(0.6f, 1.6f, 3f), body.at(), 0.03f, "$backend: the origin swings a quarter turn")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun SetLocationAndRotation_PlaceTheOrigin(backend: PhysicsBackend) {
        val body = world(backend).spawn(box(Vector3f(), Vector3f(0.3f, -0.4f, 0f)))
        val turn = Quaternionf().rotationZ(1f)

        body.setLocation(Vector3f(4f, 5f, 6f))
        body.setRotation(turn)

        assertNear(Vector3f(4f, 5f, 6f), body.at(), 1e-5f, "$backend: origin")
        val center = turn.transform(Vector3f(0.3f, -0.4f, 0f)).add(4f, 5f, 6f)
        assertNear(center, body.center(), 1e-5f, "$backend: centre")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun ColliderStaysWhereTheTransformPutsIt_ScaledAndOffset(backend: PhysicsBackend) {
        val world = world(backend)
        val collider = BoxCollider3D(Vector3f(0.5f), offset = Vector3f(0f, 1f, 0f))
        val go = box(Vector3f(0f, 10f, 0f), Vector3f(0.2f, -0.4f, 0f), collider)
        go.requireComponent<Transform>().scale.set(2f, 3f, 1f)
        world.spawn(go)

        val top = world.raycast(Vector3f(0f, 30f, 0f), Vector3f(0f, 0f, 0f), ALL_LAYERS, null).orFail()
        val side = world.raycast(Vector3f(10f, 13f, 0f), Vector3f(-10f, 13f, 0f), ALL_LAYERS, null).orFail()

        assertEquals(14.5f, top.point.y, 0.02f, "$backend: 10 + 3 x (1 + 0.5)")
        assertEquals(1f, side.point.x, 0.02f, "$backend: 2 x 0.5")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun LoweredBody_RightsItself_APlainOneFallsOver(backend: PhysicsBackend) {
        fun upAfterRest(center: Vector3f): Float {
            val world = world(backend, gravity = -9.81f)
            val ground = GameObject("Ground").apply {
                addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
                addComponent(RigidBody3D(0f, BodyType.Static))
                addComponent(BoxCollider3D(Vector3f(20f, 0.5f, 20f)))
            }
            world.add(ground)
            val body = world.spawn(box(Vector3f(0f, 0.75f, 0f), center))
            body.setRotation(Quaternionf().rotationZ(Math.toRadians(55.0).toFloat()))
            repeat(300) { world.step(1f / 60f) }
            return Vector3f(0f, 1f, 0f).rotate(body.getRotation(Quaternionf())).y
        }

        assertEquals(0f, upAfterRest(Vector3f()), 0.05f, "$backend: past 45° a cube lands on its side")
        assertEquals(1f, upAfterRest(Vector3f(0f, -0.4f, 0f)), 0.05f, "$backend: a bottom-heavy one comes back up")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun JointPivots_StayMeasuredFromTheOrigin(backend: PhysicsBackend) {
        val world = world(backend, gravity = -9.81f)
        val anchor = world.createStaticAnchor(Vector3f(0f, 5f, 0f))
        val body = world.spawn(box(Vector3f(0f, 4f, 0f), Vector3f(0f, -0.4f, 0f)))
        val axis = Vector3f(0f, 0f, 1f)
        val pivot = Vector3f(0f, 1f, 0f)
        world.addConstraint(HingeConstraint3D(anchor, body, Vector3f(), pivot, axis, Vector3f(axis), 1f, -1f))

        repeat(120) { world.step(1f / 60f) }

        assertNear(Vector3f(0f, 4f, 0f), body.at(), 0.02f, "$backend: hangs where it was hinged")
    }

    @Test
    fun DefaultBody_KeepsItsLoneShapeOnBullet() {
        val body = world(PhysicsBackend.BULLET).spawn(box(Vector3f(), Vector3f())) as BulletRigidBodyHandle

        assertInstanceOf(BoxCollisionShape::class.java, body.body.collisionShape)
    }

    @Test
    fun VelocityInPoint_IsMeasuredFromTheCentreOfMass() {
        val go = box(Vector3f(1f, 0f, 0f), Vector3f(0f, -0.5f, 0f))
        world(PhysicsBackend.BULLET).spawn(go)
        val body = go.requireComponent<RigidBody3D>()
        body.linearVelocity = Vector3f(0f, 0f, 3f)
        body.angularVelocity = Vector3f(0f, 0f, 2f)

        assertNear(Vector3f(0f, 0f, 3f), body.getVelocityInPoint(Vector3f(1f, -0.5f, 0f)), 1e-4f, "at the centre")
        assertNear(Vector3f(-1f, 0f, 3f), body.getVelocityInPoint(Vector3f(1f, 0f, 0f)), 1e-4f, "at the origin")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun ChangedCentre_IsPickedUpByTeleport_AndAnUnchangedOneKeepsTheBody(backend: PhysicsBackend) {
        val go = box(Vector3f(0f, 2f, 0f), Vector3f())
        val system = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(backend))
        val scene = Scene().apply { addChild(go) }
        SystemManager().apply {
            addSystem(system)
            loadScene(scene)
            start()
        }
        val body = go.requireComponent<RigidBody3D>()
        val first = body.rawBody.orFail()
        system.teleport(go)
        assertSame(first, body.rawBody, "$backend: same body")

        body.centerOfMass.set(0f, -0.3f, 0f)
        system.teleport(go)

        assertNotSame(first, body.rawBody, "$backend: rebuilt")
        assertEquals(Vector3f(0f, -0.3f, 0f), Vector3f(body.rawBody.orFail().centerOfMass))
        assertNear(Vector3f(0f, 2f, 0f), body.rawBody.orFail().at(), 1e-5f, "$backend: at its Transform")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun KinematicBody_IgnoresIt(backend: PhysicsBackend) {
        val go = box(Vector3f(), Vector3f(0f, -0.3f, 0f))
        go.requireComponent<RigidBody3D>().bodyType = BodyType.Kinematic

        assertEquals(0f, world(backend).spawn(go).centerOfMass.lengthSquared())
    }
}
