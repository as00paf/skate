package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.deltaDegrees
import com.pafoid.skate.engine.ecs.systems.FollowCameraSystem
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.camera.CameraSettings
import com.pafoid.skate.engine.gameplay.camera.FollowCameraRig
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.testing.orFail
import org.joml.Quaternionf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.tan

private const val BACKENDS = "com.pafoid.skate.engine.physics3d.PhysicsBackends#joints"

/** What the chase camera shows of the tuned racing car, with the settings the Racing template is to use. */
class RacingCameraTest {

    private class Chase(backend: PhysicsBackend, player: CameraSettings = CameraSettings.DEFAULT) {
        val car = RacingCarRig(backend)
        val lens = CameraComponent(fov = 45f)
        private val transform = Transform()
        private val system = FollowCameraSystem(playerSettings = { player })

        val kmh: Float get() = car.speed * 3.6f
        val distance: Float get() = transform.translation.distance(car.position())

        /** Degrees the view points further into a corner to [side] than the car does. */
        fun viewInside(side: Float): Float {
            val heading = MotionMath.yawOfRotation(car.body.rawBody.orFail().getRotation(Quaternionf()))
            return -side * deltaDegrees(FollowCameraRig.yawBehind(heading), transform.rotation.y)
        }

        /** Where the car's middle is across the screen: 0 in the centre, 1 at the edge. */
        fun offCentre(): Float {
            val seen = transform.orientation.transform(car.position().sub(transform.translation))
            return abs(seen.x / seen.z) / (tan(lens.verticalFovRadians / 2f) * 16f / 9f)
        }

        init {
            val follow = FollowCameraComponent(targetName = "Car", distance = 8f, pivotHeight = 1.2f).apply {
                usePlayerPresets = false
                autoAlignDelay = 0f
                autoAlignSharpness = 4f
                maxTrail = 0.5f
                speedFov = 13f
                lookAhead = 0.6f
            }
            car.scene.addChild(GameObject("Camera").addComponent(transform).addComponent(lens).addComponent(follow))
            system.init(car.scene)
            drive(1f)
        }

        fun drive(seconds: Float, each: () -> Boolean = { false }) = car.step(seconds) {
            car.showFrame()
            system.update(1f / 60f)
            each()
        }
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun FullThrottleThenFullBrake_WidensTheView_AndKeepsTheDistance(backend: PhysicsBackend) {
        val chase = Chase(backend)
        assertEquals(45f, chase.lens.fov, 0.1f, "$backend: at rest")
        var nearest = Float.MAX_VALUE
        var farthest = 0f
        fun measure() {
            nearest = minOf(nearest, chase.distance)
            farthest = maxOf(farthest, chase.distance)
        }

        chase.car.vehicle.throttle = 1f
        chase.drive(42f) { measure(); chase.kmh >= 200f }
        val fast = chase.lens.fov
        assertTrue(chase.kmh >= 200f, "$backend: ${chase.kmh} km/h")
        chase.car.vehicle.throttle = 0f
        chase.car.vehicle.brake = 1f
        chase.drive(12f) { measure(); chase.kmh < 1f }

        assertEquals(58f, fast, 0.5f, "$backend: at 200 km/h")
        assertTrue(nearest >= 7f && farthest <= 9f, "$backend: $nearest to $farthest m")
    }

    @ParameterizedTest
    @MethodSource(BACKENDS)
    fun OneGCorner_KeepsTheCarInTheMiddleThird_AndLooksInside(backend: PhysicsBackend) {
        for (side in listOf(1f, -1f)) {
            val chase = Chase(backend)
            chase.car.vehicle.throttle = 1f
            chase.drive(60f) { chase.kmh >= 80f }
            chase.car.vehicle.steering = side
            var offCentre = 0f
            var nearest = Float.MAX_VALUE
            var farthest = 0f
            chase.drive(5f) {
                chase.car.vehicle.throttle = if (chase.kmh < 80f) 1f else 0f
                offCentre = maxOf(offCentre, chase.offCentre())
                nearest = minOf(nearest, chase.distance)
                farthest = maxOf(farthest, chase.distance)
                false
            }
            val turnRate = chase.car.body.angularVelocity.y
            val inside = chase.viewInside(sign(turnRate))

            assertTrue(abs(turnRate) * chase.car.speed / 9.81f > 0.95f, "$backend: a 1 g corner")
            assertTrue(offCentre < 1f / 3f, "$backend: the car is $offCentre of the way to the edge")
            assertTrue(inside > 0f, "$backend: the view points $inside degrees into the corner")
            assertTrue(nearest >= 7f && farthest <= 9f, "$backend: $nearest to $farthest m")
        }
    }
}
