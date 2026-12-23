package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.scripting.api.ScriptVehicle
import com.pafoid.skate.engine.scripting.api.getComponent
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.SceneScriptPhysics
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScriptVehiclePhysicsTest {

    /** Records the last overlap query and answers it with [found]. */
    private class FakeQueries(var found: List<GameObject> = emptyList(), var rayHit: PhysicsHit? = null) : ScenePhysicsQueries {
        var shape: ColliderShape? = null
        val position = Vector3f()
        val rotation = Quaternionf()

        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) = rayHit
        override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) = listOfNotNull(rayHit)
        override fun shapeCast(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? = null
        override fun overlap(shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int, excludeBody: IPhysicsBody3D?): List<GameObject> {
            this.shape = shape
            this.position.set(position)
            this.rotation.set(rotation)
            return found
        }
    }

    private fun car(yawDegrees: Float = 0f): Pair<GameObject, VehicleComponent> {
        val vehicle = VehicleComponent()
        val go = GameObject("Car").addComponent(Transform(Vector3f(), Vector3f(1f), Vector3f(0f, yawDegrees, 0f))).addComponent(vehicle)
        return go to vehicle
    }

    @Test
    fun OverlapBox_QueriesABoxTurnedByYaw_AndReturnsEntitiesNearestFirst() {
        val queries = FakeQueries(listOf(GameObject("A"), GameObject("B")))
        val physics = SceneScriptPhysics(queries) { Vector3f(0f, -9.81f, 0f) }

        val hits = physics.overlapBox(Vector3f(1f, 2f, 3f), Vector3f(0.5f, 1f, 2f), 90f)

        assertEquals(listOf("A", "B"), hits.map { it.name })
        assertEquals(ColliderShape.Box(Vector3f(0.5f, 1f, 2f)), queries.shape)
        assertEquals(Vector3f(1f, 2f, 3f), queries.position)
        val turned = Vector3f(0f, 0f, 1f).rotate(queries.rotation)
        assertEquals(1f, turned.x, 1e-5f)
        assertEquals(0f, turned.z, 1e-5f)
    }

    @Test
    fun OverlapBox_ClampsDegenerateExtents() {
        val queries = FakeQueries()
        SceneScriptPhysics(queries) { Vector3f() }.overlapBox(Vector3f(), Vector3f(-2f, 0f, 1f))

        val half = (queries.shape as ColliderShape.Box).halfExtents
        assertEquals(2f, half.x)
        assertTrue(half.y > 0f)
        assertEquals(1f, half.z)
    }

    @Test
    fun OverlapBox_NonFiniteInput_ReturnsNothingWithoutQuerying() {
        val queries = FakeQueries(listOf(GameObject("A")))
        val physics = SceneScriptPhysics(queries) { Vector3f() }

        assertEquals(emptyList(), physics.overlapBox(Vector3f(Float.NaN, 0f, 0f), Vector3f(1f)))
        assertEquals(emptyList(), physics.overlapBox(Vector3f(), Vector3f(1f, Float.POSITIVE_INFINITY, 1f)))
        assertEquals(emptyList(), physics.overlapBox(Vector3f(), Vector3f(1f), Float.NaN))
        assertEquals(emptyList(), physics.overlapBox(Vector3f(), Vector3f(1f), Float.NEGATIVE_INFINITY))
        assertNull(queries.shape)
    }

    @Test
    fun Raycast_NonFiniteEndpoints_ReturnNoHitWithoutQuerying() {
        var queried = false
        val queries = object : ScenePhysicsQueries by FakeQueries() {
            override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
                queried = true
                return PhysicsHit(null, Vector3f(), Vector3f(0f, 1f, 0f), 0.5f)
            }
        }
        val physics = SceneScriptPhysics(queries) { Vector3f() }

        assertNull(physics.raycast(Vector3f(Float.NaN, 0f, 0f), Vector3f(0f, -1f, 0f)))
        assertNull(physics.raycast(Vector3f(), Vector3f(0f, Float.NEGATIVE_INFINITY, 0f)))
        assertTrue(!queried)
    }

    @Test
    fun Raycast_ReturnsDistanceAndGravityIsLive() {
        val queries = FakeQueries(rayHit = PhysicsHit(null, Vector3f(), Vector3f(0f, 1f, 0f), 0.25f))
        val gravity = Vector3f(0f, -9.81f, 0f)
        val physics = SceneScriptPhysics(queries) { gravity }

        assertEquals(2.5f, physics.raycast(Vector3f(), Vector3f(0f, -10f, 0f)))
        gravity.y = -3f
        assertEquals(-3f, physics.gravity.y)
        queries.rayHit = null
        assertNull(physics.raycast(Vector3f(), Vector3f(1f, 0f, 0f)))
    }

    @Test
    fun VehicleFacade_ClampsInputsAndReportsWheels() {
        val (go, vehicle) = car()
        val facade = assertNotNull(ScriptEntityImpl(go).getComponent<ScriptVehicle>())

        facade.throttle = 3f
        facade.steering = -4f
        facade.brake = -1f
        assertEquals(1f, vehicle.throttle)
        assertEquals(-1f, vehicle.steering)
        assertEquals(0f, vehicle.brake)
        facade.throttle = Float.NaN
        assertEquals(0f, vehicle.throttle)

        facade.handBrake = 2f
        assertEquals(1f, vehicle.handBrake)
        facade.handBrake = Float.NEGATIVE_INFINITY
        assertEquals(0f, vehicle.handBrake)

        assertEquals(0, facade.groundedWheels)
        assertEquals(0f, facade.speed)
        assertEquals(4, facade.wheels.size)
        assertTrue(facade.wheels.none { it.grounded || it.compression != 0f })
        vehicle.wheelStates = vehicle.wheels.map { WheelState() }
        vehicle.wheelStates[1].apply { grounded = true; compression = 0.12f; steerAngle = 0.3f; angularVelocity = 5f; rotationAngle = 1f; load = 2500f; longitudinalSlip = 0.1f; lateralSlip = 0.05f }
        vehicle.wheelStates[1].apply { contactPoint.set(1f, 0f, 2f); contactSurface = "grass" }
        vehicle.wheelStates[2].apply { contactPoint.set(5f, 5f, 5f); contactSurface = "stale" }
        val wheel = facade.wheels[1]
        vehicle.wheelStates[1].compression = 0f
        vehicle.wheelStates[1].contactPoint.zero()
        assertTrue(wheel.grounded)
        assertEquals(listOf(0.12f, 0.3f, 5f, 1f, 2500f, 0.1f, 0.05f),
            listOf(wheel.compression, wheel.steerAngle, wheel.angularVelocity, wheel.rotationAngle, wheel.load, wheel.longitudinalSlip, wheel.lateralSlip))
        assertEquals(Vector3f(1f, 0f, 2f), wheel.contactPoint, "a copy (PHY-80)")
        assertEquals("grass", wheel.contactSurface)
        assertNull(facade.wheels[2].contactPoint, "null while airborne")
        assertNull(facade.wheels[2].contactSurface)
        assertNull(ScriptEntityImpl(GameObject("NoVehicle").addComponent(Transform())).getComponent<ScriptVehicle>())
    }

    /** Steps [configure]d car on flat ground, through the simple backend, and gives its script facade and a stepper. */
    private fun driven(configure: VehicleComponent.() -> Unit = {}): Pair<ScriptVehicle, (Int) -> Unit> {
        val car = GameObject("Car").apply {
            addComponent(Transform().apply { translation.set(0f, 1.2f, 0f) })
            addComponent(RigidBody3D(1000f))
            addComponent(BoxCollider3D(Vector3f(0.2f, 0.1f, 0.2f)))
            addComponent(VehicleComponent().apply(configure))
        }
        val scene = Scene()
        scene.addChild(
            GameObject("Ground").apply {
                addComponent(Transform().apply { translation.set(0f, -0.5f, 0f) })
                addComponent(RigidBody3D(0f, BodyType.Static))
                addComponent(BoxCollider3D(Vector3f(200f, 0.5f, 200f)))
            },
        )
        scene.addChild(car)
        val system = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(PhysicsBackend.SIMPLE))
        SystemManager().apply { addSystem(system) }.also { it.loadScene(scene) }.start()
        scene.start()
        val facade = ScriptEntityImpl(car).getComponent<ScriptVehicle>().orFail()
        return facade to { steps -> repeat(steps) { system.fixedUpdate(1f / 60f) } }
    }

    @Test
    fun VehicleFacade_RpmAndGear_FollowTheDrivetrain() {
        val (car, step) = driven()
        assertEquals(0f to 0, car.rpm to car.gear, "before the first step")
        step(60)
        assertEquals(1000f to 0, car.rpm to car.gear, "idle in neutral")
        car.throttle = 1f
        step(30)
        assertEquals(1, car.gear)
        assertTrue(car.rpm > 1000f, "rpm ${car.rpm}")
        car.throttle = 0f
        car.brake = 1f
        step(240)
        assertEquals(0, car.gear, "neutral again at rest")
        car.brake = 0f
        car.throttle = -1f
        step(30)
        assertEquals(-1, car.gear)
        assertTrue(car.rpm >= 1000f && car.speed < 0f, "rpm ${car.rpm}, speed ${car.speed}")
    }

    @Test
    fun VehicleFacade_RpmWithoutDrivenWheelsOrTorque() {
        val (sled, stepSled) = driven { wheels.forEach { it.driven = false } }
        sled.throttle = 1f
        stepSled(120)
        assertTrue(sled.rpm > 1000f && sled.gear > 0, "still revs: ${sled.rpm}, ${sled.gear}")
        assertEquals(0f, sled.speed, 0.05f)

        val (weak, stepWeak) = driven { engine.maxTorque = 0f }
        weak.throttle = 1f
        stepWeak(120)
        assertEquals(1000f, weak.rpm, 1f, "no torque: idle")
    }

    @Test
    fun VehicleFacade_ForwardFollowsTheTransformWithoutABody() {
        val (go, _) = car(yawDegrees = 90f)
        val forward = ScriptEntityImpl(go).getComponent<ScriptVehicle>().orFail().forward

        assertEquals(1f, forward.x, 1e-5f)
        assertEquals(0f, forward.z, 1e-5f)
    }

    @Test
    fun LuaScript_DrivesTheVehicleAndRunsAnOverlapQuery() {
        val (go, vehicle) = car()
        val front = WheelState().apply { grounded = true; compression = 0.25f; contactSurface = "asphalt" }
        front.contactPoint.set(0f, 0f, 3f)
        vehicle.wheelStates = listOf(front, WheelState(), WheelState(), WheelState())
        val component = ScriptComponent("drive.lua").also { go.addComponent(it) }
        val queries = FakeQueries(listOf(GameObject("Wall")))
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()
        val source = """
            function onUpdate(ctx, dt)
              local car = ctx.entity.getComponent("Vehicle")
              car.throttle = 0.5
              car.steering = -0.25
              car.brake = 2
              car.handBrake = car.wheels[1].grounded and 0.75 or 0
              ctx.log.info("wheels " .. #car.wheels .. " " .. car.wheels[1].compression .. " " .. tostring(car.wheels[2].grounded))
              local w1, w2 = car.wheels[1], car.wheels[2]
              local airborne = tostring(w2.contactPoint) .. " " .. tostring(w2.contactSurface)
              ctx.log.info("contact " .. w1.contactSurface .. " " .. w1.contactPoint.z .. " " .. airborne)
              local hits = ctx.physics.overlapBox({x = 0, y = 0, z = 2}, {x = 1, y = 0.5, z = 1}, 45)
              ctx.log.info(hits[1].name .. " " .. car.groundedWheels .. " " .. tostring(car.forward.z > 0.9))
            end
        """.trimIndent()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(LuaScriptHost()) },
            services = ScriptServices(physics = SceneScriptPhysics(queries) { Vector3f() }),
            sceneRoot = { Scene() },
            onError = { errors += it },
            logSink = { _, m -> logs += m },
            readSource = { source },
        )

        runtime.update(listOf(component), 0.1f)

        assertEquals(emptyList(), errors)
        assertEquals(0.5f, vehicle.throttle)
        assertEquals(-0.25f, vehicle.steering)
        assertEquals(1f, vehicle.brake)
        assertEquals(0.75f, vehicle.handBrake, "set from the first wheel's state (PHY-61)")
        assertTrue(logs.any { it.endsWith("wheels 4 0.25 false") }, logs.toString())
        assertTrue(logs.any { it.matches(Regex(".*contact asphalt 3(\\.0)? nil nil")) }, logs.toString())
        assertEquals(Vector3f(0f, 0f, 2f), queries.position)
        assertTrue(logs.any { it.endsWith("Wall 1 true") }, logs.toString())
    }
}
