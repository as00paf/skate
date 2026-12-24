package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.render.marks.MarkRing
import com.pafoid.skate.engine.render.marks.SurfaceMarkVertices
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** The contact fields of `WheelState` read the same on `RaycastVehicleSolver` and Jolt's native vehicle. */
class WheelContactSurfaceTest {
    /** Which backend steps the vehicle, and whether Jolt's native vehicle or `RaycastVehicleSolver` runs it. */
    enum class Drive(val backend: PhysicsBackend, val native: Boolean) {
        SIMPLE(PhysicsBackend.SIMPLE, false),
        BULLET(PhysicsBackend.BULLET, false),
        JOLT_SOLVER(PhysicsBackend.JOLT, false),
        JOLT_NATIVE(PhysicsBackend.JOLT, true),
    }

    companion object {
        @JvmStatic
        fun drives(): List<Drive> = Drive.entries

        private const val DT = 1f / 60f
    }

    private fun MarkRing.heights(): List<Float> =
        List(segmentCount * 4) { vertices[it * SurfaceMarkVertices.FLOATS_PER_VERTEX + 1] }

    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() {
        worlds.forEach { it.destroy() }
    }

    /** Terrain reads "sand" from the lookup; a body named Deck has the mesh surface "metal". */
    private val surfaces = object : ContactSurfaces {
        override fun lookup(x: Float, y: Float, z: Float, out: ContactSurface): Boolean {
            out.friction = 0.8f
            out.rollingResistance = 0f
            out.surface = "sand"
            return true
        }

        override fun surfaceOf(gameObject: GameObject, x: Float, y: Float, z: Float): String? =
            if (gameObject.name == "Deck") "metal" else null
    }

    private class Rig(
        val drive: Drive,
        val physics: IPhysics3D,
        val car: GameObject,
        val vehicle: VehicleComponent,
        val body: RigidBody3D,
    ) {
        val solver = RaycastVehicleSolver(physics)

        fun steps(count: Int) = repeat(count) {
            if (drive.native) {
                physics.driveVehicle(car, vehicle)
                physics.step(DT)
                physics.readVehicle(car, vehicle)
            } else {
                solver.step(vehicle, body, DT)
                solver.endStep()
                physics.step(DT)
            }
        }
    }

    private fun world(drive: Drive): IPhysics3D = PhysicsBackends.create(drive.backend).also { worlds += it }

    /** Flat terrain at y = 0: a heightfield surface body without a GameObject, as terrain chunks are. */
    private fun terrain(physics: IPhysics3D) {
        physics.createRigidBody(ColliderShape.Heightfield(129, 1f, FloatArray(129 * 129)), 0f).apply {
            setLocation(Vector3f(-64f, 0f, -64f))
            friction = TERRAIN_FRICTION
            usesContactSurfaces = true
        }
    }

    /** A static box whose top is at y = 0. */
    private fun deck(physics: IPhysics3D, name: String = "Deck") = physics.add(GameObject(name).apply {
        addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
        addComponent(RigidBody3D(0f, BodyType.Static))
        addComponent(BoxCollider3D(Vector3f(20f, 0.5f, 20f)))
    })

    /** The default car, settled for [settle] steps. */
    private fun car(drive: Drive, physics: IPhysics3D, settle: Int = 60): Rig {
        val vehicle = VehicleComponent()
        val body = RigidBody3D(1000f)
        val car = GameObject("Car").apply {
            addComponent(Transform(Vector3f(0f, 1f, 0f)))
            addComponent(body)
            val simple = drive.backend == PhysicsBackend.SIMPLE
            val half = if (simple) Vector3f(0.2f, 0.1f, 0.2f) else Vector3f(1f, 0.3f, 1.8f)
            addComponent(BoxCollider3D(half))
            addComponent(vehicle)
            physics.add(this)
        }
        return Rig(drive, physics, car, vehicle, body).also { it.steps(settle) }
    }

    /** Every wheel grounded with its contact on the ground plane (y = 0) under its mount. */
    private fun assertContactsUnderTheWheels(rig: Rig) {
        val states = rig.vehicle.wheelStates
        assertEquals(rig.vehicle.wheels.size, states.size)
        val chassis = requireNotNull(rig.body.rawBody) { "${rig.drive}: chassis body" }.getLocation(Vector3f())
        states.forEachIndexed { i, s ->
            assertTrue(s.grounded, "${rig.drive}: wheel $i grounded")
            val mount = rig.vehicle.wheels[i].offset
            val message = "${rig.drive}: wheel $i contact ${s.contactPoint}"
            assertEquals(0f, s.contactPoint.y, 0.05f, message)
            assertTrue(s.contactNormal.distance(0f, 1f, 0f) < 0.01f, "$message, normal ${s.contactNormal}")
            assertEquals(chassis.x + mount.x, s.contactPoint.x, 0.15f, message)
            assertEquals(chassis.z + mount.z, s.contactPoint.z, 0.15f, message)
        }
    }

    @ParameterizedTest
    @MethodSource("drives")
    fun onTerrain_WheelsReadTheLookupsSurface_AtTheirContactPoints(drive: Drive) {
        val physics = world(drive)
        physics.contactSurfaces = surfaces
        terrain(physics)
        val rig = car(drive, physics)

        assertContactsUnderTheWheels(rig)
        assertEquals(List(4) { "sand" }, rig.vehicle.wheelStates.map { it.contactSurface }, "$drive")
    }

    @ParameterizedTest
    @MethodSource("drives")
    fun onABody_WheelsReadItsMeshSurface(drive: Drive) {
        val physics = world(drive)
        physics.contactSurfaces = surfaces
        deck(physics)
        val rig = car(drive, physics)

        assertContactsUnderTheWheels(rig)
        assertEquals(List(4) { "metal" }, rig.vehicle.wheelStates.map { it.contactSurface }, "$drive")
    }

    @ParameterizedTest
    @MethodSource("drives")
    fun drivingOverABody_ItsWheelContactsLayMarksOnTheSurface(drive: Drive) {
        val physics = world(drive)
        deck(physics)
        val rig = car(drive, physics)
        val marks = MarkRing(200, SurfaceMarkVertices.FLOATS_PER_SEGMENT)
        val strips = rig.vehicle.wheels.map { marks.strip(0.2f) }

        rig.vehicle.throttle = 1f
        repeat(120) {
            rig.steps(1)
            rig.vehicle.wheelStates.forEachIndexed { i, s -> strips[i].add(s.contactPoint, s.contactNormal, 0.6f) }
        }

        assertTrue(marks.segmentCount >= 4, "$drive: ${marks.segmentCount} segments")
        for (y in marks.heights()) assertEquals(0.01f, y, 0.05f, "$drive")
    }

    @ParameterizedTest
    @MethodSource("drives")
    fun inTheAir_WheelsHaveNoContactPointNorSurface(drive: Drive) {
        val physics = world(drive)
        physics.contactSurfaces = surfaces
        deck(physics)
        val rig = car(drive, physics)
        assertTrue(rig.vehicle.wheelStates.all { it.contactSurface == "metal" }, "$drive: grounded first")

        requireNotNull(rig.body.rawBody) { "$drive: chassis body" }.apply {
            setLocation(Vector3f(0f, 50f, 0f))
            linearVelocity = Vector3f()
        }
        rig.steps(3)

        rig.vehicle.wheelStates.forEachIndexed { i, s ->
            assertTrue(!s.grounded, "$drive: wheel $i airborne")
            assertNull(s.contactSurface, "$drive: wheel $i")
            assertEquals(Vector3f(), s.contactPoint, "$drive: wheel $i")
            assertEquals(Vector3f(), s.contactNormal, "$drive: wheel $i")
        }
    }

    @ParameterizedTest
    @MethodSource("drives")
    fun withoutALookup_GroundedWheelsHaveAContactPoint_ButNoSurface(drive: Drive) {
        val physics = world(drive)
        deck(physics)
        val rig = car(drive, physics)

        assertContactsUnderTheWheels(rig)
        assertTrue(rig.vehicle.wheelStates.all { it.contactSurface == null }, "$drive")
    }
}
