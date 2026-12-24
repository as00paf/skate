package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleDriveComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.abs
import kotlin.math.atan2

class RacingCarFiguresTest {

    private fun drive(backend: PhysicsBackend, surface: SurfaceType = SurfaceTypes.ASPHALT) =
        RacingDrive(backend, Vector3f(0f, RacingTemplate.START_HEIGHT, 0f), scene = flat(surface))

    private fun flat(surface: SurfaceType): Scene {
        val scene = Scene("Flat")
        for (x in -1..1) for (z in -1..14) scene.children.add(tile(x, z, surface))
        scene.children.add(RacingTemplate.circuit().children.single { it.name == RacingTemplate.CAR })
        return scene
    }

    private fun tile(x: Int, z: Int, surface: SurfaceType): GameObject {
        val material = Material().also { it.surface = surface.id }
        return GameObject("Ground $x $z")
            .addComponent(Transform(Vector3f(TILE * x, -0.5f, TILE * z), Vector3f(TILE / 2f, 0.5f, TILE / 2f)))
            .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), material))
            .addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
            .addComponent(BoxCollider3D(Vector3f(1f)))
    }

    private fun RacingDrive.until(seconds: Float, done: () -> Boolean): Float {
        var steps = 0
        while (steps < seconds / RacingDrive.DT) {
            step()
            steps++
            if (done()) break
        }
        return steps * RacingDrive.DT
    }

    private fun RacingDrive.rollAt(kmh: Float) {
        vehicle.throttle = 1f
        until(60f) { speed * KMH >= kmh }
        vehicle.throttle = 0f
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `full throttle reaches 100 in about 5 s with little wheelspin, then the top speed`(backend: PhysicsBackend) =
        drive(backend).use { car ->
            car.vehicle.throttle = 1f
            var spinning = 0
            val time = car.until(10f) {
                if (car.vehicle.wheelStates.drop(2).any { it.longitudinalSlip > 0.2f }) spinning++
                car.speed * KMH >= 100f
            }
            assertTrue(time in 4.5f..5.5f, "$backend: 0-100 km/h in $time s")
            assertTrue(spinning * RacingDrive.DT < 0.1f * time, "$backend: over 20% slip in $spinning steps of $time s")
            car.step(40 * 60)
            assertTrue(car.speed * KMH in 200f..220f, "$backend: top speed ${car.speed * KMH} km/h")
        }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `full brake stops from 100 no later than locked wheels do, and no wheel locks`(backend: PhysicsBackend) {
        val (distance, locked) = drive(backend).use { car -> stopFromHundred(car) }
        val (lockedDistance, lockedSteps) = drive(backend).use { car ->
            car.vehicle.wheels.forEach { it.maxBrakeTorque *= 4f }
            val drive = car.vehicle.gameObject?.getComponent<VehicleDriveComponent>()
            requireNotNull(drive).config.antiLock = 0f
            stopFromHundred(car)
        }
        assertEquals(0, locked, "$backend: steps with a locked wheel")
        assertTrue(lockedSteps > 100, "$backend: the wheels lock without the anti-lock brakes")
        assertTrue(distance <= lockedDistance, "$backend: 100-0 km/h in $distance m, locked $lockedDistance m")
    }

    private fun stopFromHundred(car: RacingDrive): Pair<Float, Int> {
        car.rollAt(100f)
        val start = car.position
        car.vehicle.brake = 1f
        var locked = 0
        car.until(10f) {
            val rolling = car.vehicle.wheelStates.map { abs(it.angularVelocity) * car.vehicle.wheels[0].radius }
            if (car.speed > 3f && rolling.any { it < 0.1f * car.speed }) locked++
            car.speed < 0.1f
        }
        return car.position.distance(start) to locked
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `full steering corners at about 1 g, with grip in front and a visible lean`(backend: PhysicsBackend) {
        for (kmh in listOf(40f, 80f, 120f)) for (side in listOf(-1f, 1f)) {
            val corner = drive(backend).use { corner(it, kmh, side) }
            val case = "$backend at $kmh km/h, steering $side"
            assertTrue(corner.frontSlip < 8f, "$case: front slip ${corner.frontSlip} degrees")
            assertTrue(corner.lean in 3f..5f, "$case: leans ${corner.lean} degrees out of the corner")
            if (kmh == 80f) assertTrue(corner.g in 1f..1.2f, "$case: ${corner.g} g")
        }
    }

    private class Corner(var frontSlip: Float = 0f, var g: Float = 0f, var lean: Float = 0f)

    private fun corner(car: RacingDrive, kmh: Float, side: Float): Corner {
        car.rollAt(kmh)
        car.vehicle.steering = side
        val result = Corner()
        repeat(2 * SETTLED) { step ->
            car.vehicle.throttle = if (car.speed * KMH < kmh) 1f else 0f
            car.step()
            val slip = car.vehicle.wheelStates.take(2).maxOf { it.lateralSlip }
            result.frontSlip = maxOf(result.frontSlip, Math.toDegrees(slip.toDouble()).toFloat())
            if (step >= SETTLED) {
                result.g += abs(car.body.angularVelocity.y) * car.speed / 9.81f / SETTLED
                result.lean += side * car.leanLeftDegrees / SETTLED
            }
        }
        return result
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `gravel stops a coasting car in under half the asphalt distance`(backend: PhysicsBackend) {
        val (asphalt, gravel) = listOf(SurfaceTypes.ASPHALT, SurfaceTypes.GRAVEL).map { surface ->
            drive(backend, surface).use { car ->
                car.rollAt(80f)
                val start = car.position
                car.until(120f) { car.speed < 1f }
                car.position.distance(start)
            }
        }
        assertTrue(gravel < 0.5f * asphalt, "$backend: $gravel m on gravel, $asphalt m on asphalt")
    }

    private fun RacingDrive.drift(side: Float): Float {
        val velocity = requireNotNull(body.rawBody).getRotation(Quaternionf()).transformInverse(body.linearVelocity)
        return Math.toDegrees(atan2(side * velocity.x, velocity.z).toDouble()).toFloat()
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `half a second of hand brake at 80 starts a drift that countersteer holds and release ends`(
        backend: PhysicsBackend,
    ) {
        for (side in listOf(-1f, 1f)) drive(backend).use { car ->
            val case = "$backend, turning $side"
            car.rollAt(80f)
            car.vehicle.steering = side
            car.vehicle.handBrake = 1f
            car.until(0.5f) { false }
            car.vehicle.handBrake = 0f
            car.vehicle.throttle = 1f
            car.vehicle.steering = -side
            assertTrue(car.until(0.5f) { car.drift(side) >= 20f } < 0.4f, "$case: slides ${car.drift(side)} degrees")
            car.until(1.5f) {
                assertTrue(car.drift(side) in 20f..40f, "$case: slides ${car.drift(side)} degrees under countersteer")
                false
            }
            car.vehicle.throttle = 0f
            car.vehicle.steering = 0f
            car.until(1f) { false }
            car.until(2f) {
                assertTrue(abs(car.drift(side)) < 5f, "$case: slides ${car.drift(side)} degrees after the release")
                false
            }
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `a drift at hairpin speed turns the car by 45 degrees or more in under 2 s`(backend: PhysicsBackend) =
        drive(backend).use { car ->
            car.rollAt(50f)
            car.vehicle.steering = 1f
            car.vehicle.handBrake = 1f
            car.until(0.5f) { false }
            car.vehicle.handBrake = 0f
            car.vehicle.throttle = 1f
            val before = car.body.linearVelocity
            car.until(1.7f) { false }
            val turned = Math.toDegrees(before.angle(car.body.linearVelocity).toDouble()).toFloat()
            assertTrue(turned > 45f, "$backend: turned $turned degrees")
            assertTrue(car.drift(1f) > 15f, "$backend: slides ${car.drift(1f)} degrees")
        }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun `lifting off in a fast corner does not spin the car`(backend: PhysicsBackend) = drive(backend).use { car ->
        car.rollAt(120f)
        car.vehicle.steering = 1f
        car.until(2f) {
            assertTrue(abs(car.drift(1f)) < 15f, "$backend: slides ${car.drift(1f)} degrees")
            false
        }
    }

    private companion object {
        const val TILE = 200f
        const val KMH = 3.6f
        const val SETTLED = 150
    }
}
