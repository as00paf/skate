package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.LinearCurves
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriveComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverComponent
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

/** One vehicle's pose in one step, and its inputs. */
internal class DrivenVehicle(val go: GameObject, val vehicle: VehicleComponent, body: IRigidBodyHandle) {
    val position: Vector3f = body.getLocation(Vector3f())
    val velocity = Vector3f(body.linearVelocity)
    private val rotation = body.getRotation(Quaternionf())
    private val yaw = MotionMath.yawOfRotation(rotation)

    /** Speed forwards, in m/s. */
    val speed: Float = rotation.transformInverse(Vector3f(velocity)).z

    /** Height of its up vector: 1 on its wheels, -1 on its roof. */
    val upright: Float = rotation.transform(Vector3f(0f, 1f, 0f)).y

    val onItsWheels: Boolean get() = vehicle.wheelStates.isNotEmpty() && vehicle.wheelStates.all { it.grounded }

    val grip: Float?
        get() = vehicle.wheelStates.filter { it.grounded }.takeIf { it.isNotEmpty() }
            ?.let { wheels -> wheels.sumOf { it.sideGrip.toDouble() }.toFloat() / wheels.size }

    private val wheelbase = VehicleDriverModel.wheelbase(vehicle.wheels)

    /** What this vehicle is to the others on [line], [place] metres along it. */
    fun onRoad(line: DrivingLine, place: Float, driver: VehicleDriverComponent?): RoadUser {
        val direction = line.yawAt(place)
        val beside = Vector3f(position).sub(line.pointAt(place))
        val side = beside.dot(MotionMath.directionOfYaw(direction + HALF_PI))
        return RoadUser(
            go, place, side,
            speed = velocity.dot(MotionMath.directionOfYaw(direction)),
            halfLength = vehicle.wheels.maxOfOrNull { abs(it.offset.z) + 2f * it.radius } ?: 0f,
            halfWidth = vehicle.wheels.maxOfOrNull { abs(it.offset.x) + it.width / 2f } ?: 0f,
        ).also {
            it.wantedSide = driver?.traffic?.wantedSide ?: side
            it.pace = driver?.skill
        }
    }

    fun drive(driver: VehicleDriverComponent, line: DrivingLine, allowed: Float, maxThrottle: Float) {
        vehicle.throttle = ((allowed - speed) * THROTTLE_GAIN).coerceIn(0f, maxThrottle)
        vehicle.brake = ((speed - allowed) * BRAKE_GAIN).coerceIn(0f, 1f)
        vehicle.handBrake = 0f
        vehicle.steering = steering(driver, line)
    }

    /** Backs out with the wheels turned the other way, which swings the front towards the road. */
    fun reverse(driver: VehicleDriverComponent, line: DrivingLine) {
        vehicle.throttle = -REVERSE_THROTTLE
        vehicle.brake = 0f
        vehicle.handBrake = 0f
        vehicle.steering = -steering(driver, line)
    }

    fun hold() {
        vehicle.throttle = 0f
        vehicle.steering = 0f
        vehicle.brake = 1f
        vehicle.handBrake = if (abs(speed) < PARKING_SPEED) 1f else 0f
    }

    private fun steering(driver: VehicleDriverComponent, line: DrivingLine): Float {
        val aim = VehicleDriverModel.aim(line, driver.distance, driver.traffic.side, speed, wheelbase)
        val assists = go.getComponent<VehicleDriveComponent>()?.takeIf { it.enabled }
        val share = assists?.let { LinearCurves.value(it.config.steerSpeedCurve, abs(speed)) } ?: 1f
        val maxAngle = vehicle.maxSteerAngle * share
        if (maxAngle <= 0f) return 0f
        return -VehicleDriverModel.wheelAngle(position, yaw, aim, wheelbase, maxAngle) / maxAngle
    }

    private companion object {
        const val HALF_PI = (Math.PI / 2.0).toFloat()

        /** Throttle and brake for each m/s under or over the allowed speed. */
        const val THROTTLE_GAIN = 1f
        const val BRAKE_GAIN = 0.5f

        const val REVERSE_THROTTLE = 0.6f
        const val PARKING_SPEED = 1f
    }
}
