package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.abs

/** Full steering on dry asphalt slides the tyres instead of tipping the vehicle, for every preset on wheels. */
class VehicleCorneringTest {

    private class Rig(backend: PhysicsBackend, preset: VehiclePreset, lowered: Boolean) {
        val spec = VehiclePresets.spec(preset)
        val vehicle = VehiclePresets.create(preset)
        val body = RigidBody3D(spec.mass)
        val system: PhysicsSystem

        init {
            val half = spec.chassisHalfExtents
            val low = VehiclePresets.centerOfMass(preset, Vector3f(half).negate(), Vector3f(half))
            if (lowered) body.centerOfMass.set(low)
            val scene = Scene()
            for (x in -2..2) for (z in -2..2) scene.addChild(GameObject("Ground $x $z").apply {
                addComponent(Transform().apply { translation.set(200f * x, -0.5f, 200f * z) })
                addComponent(RigidBody3D(0f, BodyType.Static).apply { friction = 1f })
                addComponent(BoxCollider3D(Vector3f(100f, 0.5f, 100f)))
            })
            scene.addChild(GameObject("Vehicle").apply {
                addComponent(Transform().apply { translation.set(0f, 1f, -80f) })
                addComponent(body)
                addComponent(BoxCollider3D(Vector3f(half)))
                addComponent(vehicle)
            })
            system = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(backend))
            val manager = SystemManager()
            manager.addSystem(system)
            manager.loadScene(scene)
            manager.start()
            scene.start()
        }

        fun step(seconds: Float, sample: () -> Unit = {}) = repeat((seconds * 60f).toInt()) {
            system.fixedUpdate(1f / 60f)
            sample()
        }

        val upright: Float get() = Vector3f(0f, 1f, 0f).rotate(body.rawBody.orFail().getRotation(Quaternionf())).y

        /** Radians turned during [corner]. */
        var turned = 0f
            private set

        /** The lowest up vector over 5 s of full steering entered at [kmh]. */
        fun corner(kmh: Float, throttle: Float): Float {
            step(1.5f)
            body.linearVelocity = Vector3f(0f, 0f, kmh / 3.6f)
            vehicle.throttle = throttle
            step(0.5f)
            vehicle.steering = 1f
            var lowest = upright
            turned = 0f
            step(5f) {
                lowest = minOf(lowest, upright)
                turned += abs(body.angularVelocity.y) / 60f
            }
            return lowest
        }
    }

    @ParameterizedTest
    @MethodSource("wheeledPresets")
    fun fullSteering_HeldFiveSeconds_KeepsTheVehicleUpright(backend: PhysicsBackend, preset: VehiclePreset) {
        for (kmh in listOf(40f, 80f, 120f)) for (throttle in listOf(0f, 1f)) {
            val rig = Rig(backend, preset, lowered = true)
            val up = rig.corner(kmh, throttle)
            val run = "$backend $preset at $kmh km/h, throttle $throttle"
            assertTrue(up > 0.9f, "$run: up $up")
            assertTrue(rig.turned > 1f, "$run: turned only ${rig.turned} rad")
            assertTrue(rig.vehicle.wheelStates.all { it.grounded }, "$run: still on its wheels")
        }
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun fullSteering_WithoutThePresetsCentreOfMass_RollsTheCarOver(backend: PhysicsBackend) {
        val lowest = Rig(backend, VehiclePreset.CAR, lowered = false).corner(80f, throttle = 0f)

        assertTrue(lowest < 0.5f, "$backend: the high car tips (up $lowest)")
    }

    companion object {
        @JvmStatic
        fun wheeledPresets(): List<Arguments> = PhysicsBackends.joints().flatMap { backend ->
            VehiclePreset.entries.filter { !VehiclePresets.spec(it).runner }.map { Arguments.of(backend, it) }
        }
    }
}
