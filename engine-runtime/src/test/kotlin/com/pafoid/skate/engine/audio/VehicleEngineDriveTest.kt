package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

/** The engine and skid sounds of a 1500 kg car driven by the real physics on a flat asphalt plane. */
class VehicleEngineDriveTest {

    private class Drive(backend: PhysicsBackend) : AutoCloseable {
        val vehicle = VehicleComponent().also { v -> v.wheels.forEach { it.offset.y = -0.2f } }
        private val body = RigidBody3D(1500f).also { it.centerOfMass.set(0f, -0.4f, 0f) }
        private val world = PhysicsBackends.create(backend)
        private val system = PhysicsSystem(mockk(relaxed = true), null, world)
        private val contact = TyreContact()
        private val surfaces = SurfaceAudioConfig()
        private val config = VehicleEngineAudioConfig()
        private val engine = VehicleEngineAudio()

        val rpm: Float get() = engine.rpm
        val slipAngle: Float get() = contact.slipAngle
        val speed: Float get() = body.linearVelocity.length()
        var skid = 0f

        init {
            val scene = Scene()
            for (x in -2..2) for (z in 0..6) scene.addChild(ground(100f * x, 100f * z))
            scene.addChild(
                GameObject("Car").addComponent(Transform().apply { translation.set(0f, 1.2f, 0f) }).addComponent(body)
                    .addComponent(BoxCollider3D(Vector3f(0.9f, 0.3f, 2f))).addComponent(vehicle),
            )
            SystemManager().apply {
                addSystem(system)
                loadScene(scene)
                start()
            }
            scene.start()
            repeat(60) { step() }
        }

        private fun ground(x: Float, z: Float) = GameObject("Ground")
            .addComponent(Transform().apply { translation.set(x, -0.5f, z) })
            .addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
            .addComponent(BoxCollider3D(Vector3f(50f, 0.5f, 50f)))

        fun step() {
            system.fixedUpdate(DT)
            engine.update(vehicle, config, DT)
            engine.endShift()
            val radius = { i: Int -> vehicle.wheels[i].radius }
            TyreAudio.aggregate(vehicle.wheelStates, radius, speed, { _, _ -> SurfaceTypes.ASPHALT }, contact)
            skid = TyreAudio.skidLevel(contact, surfaces)
        }

        override fun close() = world.destroy()
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun CleanLaunch_PitchRisesInEachGear_DropsOnEachUpshift_AndTheTyresAreSilent(backend: PhysicsBackend) {
        Drive(backend).use { drive ->
            drive.vehicle.throttle = 0.4f
            var gear = 1
            var sinceShift = 0
            var peak = 0f
            var atShift = 0f
            var upshifts = 0
            repeat(16 * 60) { frame ->
                drive.step()
                assertEquals(0f, drive.skid, "$backend: skid at frame $frame")
                if (drive.vehicle.currentGear > gear) {
                    gear = drive.vehicle.currentGear
                    atShift = drive.rpm
                    sinceShift = 0
                    peak = 0f
                    upshifts++
                }
                sinceShift++
                if (upshifts > 0 && sinceShift == SETTLED) {
                    assertTrue(drive.rpm < 0.85f * atShift, "$backend: gear $gear from $atShift to ${drive.rpm} rpm")
                }
                if (sinceShift > SETTLED) {
                    assertTrue(drive.rpm > 0.98f * peak, "$backend: gear $gear falls from $peak to ${drive.rpm} rpm")
                    peak = maxOf(peak, drive.rpm)
                }
            }
            assertTrue(upshifts >= 2, "$backend: $upshifts upshifts")
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun TighteningCorner_TheTyresAreHeardOnceTheySlideOver8Degrees(backend: PhysicsBackend) {
        Drive(backend).use { drive ->
            var gripping = 0
            var sliding = 0
            repeat(8 * 60) { frame ->
                drive.vehicle.throttle = if (frame < 240) 0.4f else 0.3f
                drive.vehicle.steering = ((frame - 240) / 240f).coerceAtLeast(0f)
                drive.step()
                if (drive.speed < MOVING) return@repeat
                if (drive.slipAngle > 8f) {
                    sliding++
                    assertTrue(drive.skid > 0.1f, "$backend: ${drive.slipAngle} degrees, skid ${drive.skid}")
                } else {
                    gripping++
                    assertEquals(0f, drive.skid, "$backend: ${drive.slipAngle} degrees at frame $frame")
                }
            }
            assertTrue(gripping > 180 && sliding > 60, "$backend: $gripping frames of grip, $sliding of slide")
        }
    }

    private companion object {
        const val DT = 1f / 60f

        /** Slower than this (m/s) the slip angle of a wheel is noise. */
        const val MOVING = 3f

        /** Frames until an automatic shift is over and the clutch has pulled the engine down to the new gear. */
        const val SETTLED = 66
    }
}
