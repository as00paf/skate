package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.acos

/** `VehicleComponent.maxPitchRollAngle` must hold the chassis up on Bullet (RaycastVehicleSolver) as on Jolt. */
class VehiclePitchRollLimitTest {

    /** Largest lean from world up, in radians, of an airborne car spun about its roll axis for one second. */
    private fun maxTiltOfSpinningCar(backend: PhysicsBackend, maxPitchRollAngle: Float): Float {
        if (backend == PhysicsBackend.BULLET) NativeLibraryLoader().loadNativeLibrary()
        val world = Physics3DFactory.create(mockk(relaxed = true), backend) {
            error("$backend unavailable: ${it.reason}")
        }
        val vehicle = VehicleComponent(maxPitchRollAngle = maxPitchRollAngle)
        val body = RigidBody3D(1000f)
        val scene = Scene()
        scene.addChild(GameObject("Car").apply {
            addComponent(Transform().apply { translation.set(0f, 50f, 0f) })
            addComponent(body)
            addComponent(BoxCollider3D(Vector3f(1f, 0.3f, 1.8f)))
            addComponent(vehicle)
        })
        val system = PhysicsSystem(mockk(relaxed = true), null, world)
        SystemManager().apply {
            addSystem(system)
            loadScene(scene)
            start()
        }
        scene.start()
        system.fixedUpdate(1f / 60f)
        body.angularVelocity = Vector3f(0f, 0f, 3f)

        var maxTilt = 0f
        val rotation = Quaternionf()
        val up = Vector3f()
        repeat(60) {
            system.fixedUpdate(1f / 60f)
            body.rawBody.orFail().getRotation(rotation)
            rotation.transform(up.set(0f, 1f, 0f))
            maxTilt = maxOf(maxTilt, acos(up.y.coerceIn(-1f, 1f)))
        }
        return maxTilt
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun maxPitchRollAngle_SpinningChassis_StopsLeaningAtTheLimit(backend: PhysicsBackend) {
        val tilt = maxTiltOfSpinningCar(backend, maxPitchRollAngle = 0.4f)

        assertTrue(tilt < 0.5f, "$backend leaned to $tilt rad past a 0.4 rad limit")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun maxPitchRollAngle_DefaultPi_LeavesTheChassisFree(backend: PhysicsBackend) {
        val tilt = maxTiltOfSpinningCar(backend, maxPitchRollAngle = Math.PI.toFloat())

        assertTrue(tilt > 1.5f, "$backend only leaned to $tilt rad without a limit")
    }
}
