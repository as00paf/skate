package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.abs

/** Wheels on terrain take the surface's friction and rolling resistance; runners slide like a sled. */
class VehicleSurfaceFrictionTest {
    companion object {
        @JvmStatic
        fun backends(): List<PhysicsBackend> = PhysicsBackends.core() + PhysicsBackend.SIMPLE

        private const val DT = 1f / 60f
    }

    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() {
        worlds.forEach { it.destroy() }
    }

    private class Rig(val physics: IPhysics3D, val vehicle: VehicleComponent, val body: RigidBody3D) {
        val solver = RaycastVehicleSolver(physics)

        fun steps(seconds: Float) = repeat((seconds / DT).toInt()) {
            solver.step(vehicle, body, DT)
            solver.endStep()
            physics.step(DT)
        }

        val position: Vector3f get() = body.rawBody!!.getLocation(Vector3f())
        val velocity: Vector3f get() = Vector3f(body.rawBody!!.linearVelocity)

        fun push(velocity: Vector3f) {
            body.rawBody!!.linearVelocity = velocity
        }
    }

    /** Flat terrain (a heightfield surface body without a GameObject, as terrain chunks are) of [surface]. */
    private class Chassis(val mass: Float, val half: Vector3f, val y: Float)

    private fun rig(backend: PhysicsBackend, surface: SurfaceType, vehicle: VehicleComponent, chassis: Chassis): Rig {
        val physics = PhysicsBackends.create(backend).also { worlds += it }
        physics.createRigidBody(ColliderShape.Heightfield(129, 1f, FloatArray(129 * 129)), 0f).apply {
            setLocation(Vector3f(-64f, 0f, -64f))
            friction = TERRAIN_FRICTION
            usesContactSurfaces = true
        }
        physics.contactSurfaces = ContactSurfaces { _, _, _, out ->
            out.friction = surface.friction
            out.rollingResistance = surface.rollingResistance
            true
        }
        val body = RigidBody3D(chassis.mass)
        GameObject("Vehicle").apply {
            addComponent(Transform(Vector3f(0f, chassis.y, 0f)))
            addComponent(body)
            // Simple collides a box chassis with the ground it rides over; a small one stays clear
            // (as in VehicleScenarioTest)
            val half = if (backend == PhysicsBackend.SIMPLE) Vector3f(0.2f, 0.1f, 0.2f) else chassis.half
            addComponent(BoxCollider3D(half))
            addComponent(vehicle)
            physics.add(this)
        }
        return Rig(physics, vehicle, body)
    }

    /** A 120 kg sled on four runner contacts, chassis bottom about 0.15 m above the snow. */
    private fun sled(backend: PhysicsBackend, surface: SurfaceType): Rig {
        val runners = listOf(-0.8f, 0.8f).flatMap { z ->
            listOf(-0.4f, 0.4f).map { x ->
                WheelConfig(
                    Vector3f(x, -0.15f, z), radius = 0.1f, steerable = z > 0f, runner = true,
                    suspensionMinLength = 0.05f, suspensionMaxLength = 0.2f,
                    suspensionFrequency = 3f, suspensionDampingRatio = 0.7f,
                )
            }
        }
        val vehicle = VehicleComponent(wheels = runners.toMutableList(), antiRollBars = mutableListOf())
        return rig(backend, surface, vehicle, Chassis(120f, Vector3f(0.5f, 0.15f, 1f), 0.6f)).also { it.steps(1f) }
    }

    private fun car(backend: PhysicsBackend, surface: SurfaceType): Rig =
        rig(backend, surface, VehicleComponent(), Chassis(1000f, Vector3f(1f, 0.3f, 1.8f), 1f)).also { it.steps(1f) }

    /** Distance the sled glides along +Z in [seconds] after a push at [speed]. */
    private fun glide(backend: PhysicsBackend, surface: SurfaceType, speed: Float, seconds: Float): Float {
        val sled = sled(backend, surface)
        val start = sled.position.z
        sled.push(Vector3f(0f, 0f, speed))
        sled.steps(seconds)
        val runners = sled.vehicle.wheelStates
        assertTrue(runners.all { it.grounded && it.angularVelocity == 0f }, "$backend: runners grounded and never spin")
        return sled.position.z - start
    }

    /** Sideways speed the sled keeps [seconds] after a sideways push at [speed]. */
    private fun sidewaysSpeedLeft(backend: PhysicsBackend, surface: SurfaceType, speed: Float, seconds: Float): Float {
        val sled = sled(backend, surface)
        sled.push(Vector3f(speed, 0f, 0f))
        sled.steps(seconds)
        return abs(sled.velocity.x)
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun aSled_SlidesFarOnSnow_AndBarelyOnSand(backend: PhysicsBackend) {
        val snow = glide(backend, SurfaceTypes.SNOW, speed = 6f, seconds = 3f)
        val sand = glide(backend, SurfaceTypes.SAND, speed = 6f, seconds = 3f)

        // Coulomb friction 0.12 from 6 m/s: about 12.7 m in 3 s; sand (0.55) stops it in about 3.3 m
        assertTrue(snow > 9f, "$backend: the sled slid $snow m on snow")
        assertTrue(snow > 2.5f * sand, "$backend: snow $snow m vs sand $sand m")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun aSled_SlipsSidewaysOnIce_MoreThanOnSnow(backend: PhysicsBackend) {
        val ice = sidewaysSpeedLeft(backend, SurfaceTypes.ICE, speed = 4f, seconds = 2f)
        val snow = sidewaysSpeedLeft(backend, SurfaceTypes.SNOW, speed = 4f, seconds = 2f)

        // Lateral grip is the curve (1 when sliding sideways) times the ground:
        // 0.03 keeps about 3.4 m/s, 0.12 about 1.6
        assertTrue(ice > 3f, "$backend: sideways speed left on ice $ice m/s")
        assertTrue(ice > 1.5f * snow, "$backend: ice $ice m/s vs snow $snow m/s")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun aSled_IgnoresThrottleAndBrakes(backend: PhysicsBackend) {
        val sled = sled(backend, SurfaceTypes.SNOW)
        sled.vehicle.wheels.forEach { it.driven = true }
        sled.vehicle.throttle = 1f
        sled.steps(1f)
        assertEquals(0f, sled.velocity.length(), 0.05f, "$backend: runners are not driven")

        sled.vehicle.throttle = 0f
        sled.vehicle.brake = 1f
        sled.push(Vector3f(0f, 0f, 6f))
        sled.steps(1f)
        // Snow friction alone: 6 − 1.18 m/s after 1 s
        assertEquals(4.8f, sled.velocity.z, 0.5f, "$backend: brakes do not grip on runners")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun aBrakingCar_StopsLaterOnIce_ThanOnConcrete(backend: PhysicsBackend) {
        fun brakingDistance(surface: SurfaceType): Float {
            val car = car(backend, surface)
            car.push(Vector3f(0f, 0f, 10f))
            car.steps(0.2f)
            val start = car.position.z
            car.vehicle.brake = 1f
            car.steps(3f)
            return car.position.z - start
        }
        val ice = brakingDistance(SurfaceTypes.ICE)
        val concrete = brakingDistance(SurfaceTypes.PARK_CONCRETE)

        assertTrue(ice > 2f * concrete, "$backend: ice $ice m vs concrete $concrete m")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun aRollingCar_SlowsSoonerOnSand_ThanOnConcrete(backend: PhysicsBackend) {
        fun speedLeft(surface: SurfaceType): Float {
            val car = car(backend, surface)
            car.push(Vector3f(0f, 0f, 10f))
            car.steps(3f)
            return car.velocity.z
        }
        val sand = speedLeft(SurfaceTypes.SAND)
        val concrete = speedLeft(SurfaceTypes.PARK_CONCRETE)

        // Rolling resistance 0.35 /s against 0.01 /s: about 3.5 m/s left against 9.7
        assertTrue(concrete > 8.5f, "$backend: concrete keeps $concrete m/s")
        assertTrue(sand < 0.6f * concrete, "$backend: sand $sand m/s vs concrete $concrete m/s")
    }
}
