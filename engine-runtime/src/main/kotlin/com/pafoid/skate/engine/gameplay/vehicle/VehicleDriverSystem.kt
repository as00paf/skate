package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.LinearCurves
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriveComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverState
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.isActiveInHierarchy
import com.pafoid.skate.engine.requireComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.min
import kotlin.reflect.KClass

/** Sets the inputs of every vehicle with a [VehicleDriverComponent] before the physics step reads them. */
class VehicleDriverSystem : System() {
    override val phase: SystemPhase get() = SystemPhase.FIXED_UPDATE

    override val runsBefore: List<KClass<out System>> get() = listOf(PhysicsSystem::class)

    private val vehicles = query(VehicleDriverComponent::class, VehicleComponent::class, RigidBody3D::class)
    private val paths = query(DrivingPathComponent::class)

    private val position = Vector3f()
    private val rotation = Quaternionf()
    private val velocity = Vector3f()
    private val point = Vector3f()

    override fun fixedUpdate(fixedDt: Float) {
        if (vehicles.entities.isEmpty()) return
        paths.forEach { it.requireComponent<DrivingPathComponent>().refresh() }
        vehicles.forEach { if (it.isActiveInHierarchy()) step(it) }
    }

    private fun step(go: GameObject) {
        val driver = go.requireComponent<VehicleDriverComponent>()
        val vehicle = go.requireComponent<VehicleComponent>()
        val body = go.requireComponent<RigidBody3D>().rawBody
        if (!driver.enabled || !vehicle.enabled || body == null) return
        body.getLocation(position)
        body.getRotation(rotation)
        val speed = rotation.transformInverse(velocity.set(body.linearVelocity)).z
        readGrip(driver, vehicle)

        val path = pathOf(driver)
        val line = path?.line
        driver.followed = path
        if (line != null) locate(driver, line, path.halfWidth)
        driver.state = stateOf(driver, line)
        if (line != null && driver.state == VehicleDriverState.DRIVING) {
            drive(driver, vehicle, line, speed, steerShare(go, speed))
        } else {
            hold(vehicle, speed)
        }
    }

    private fun stateOf(driver: VehicleDriverComponent, line: DrivingLine?): VehicleDriverState = when {
        line == null -> VehicleDriverState.NO_PATH
        !driver.driving -> VehicleDriverState.HOLDING
        !line.loop && line.length - driver.distance < ARRIVED_WITHIN -> VehicleDriverState.ARRIVED
        else -> VehicleDriverState.DRIVING
    }

    private fun drive(
        driver: VehicleDriverComponent, vehicle: VehicleComponent, line: DrivingLine, speed: Float, steerShare: Float,
    ) {
        val allowed = VehicleDriverModel.allowedSpeed(line, driver.distance, speed, driver.grip, driver.skill)
        val maxThrottle = VehicleDriverModel.maxThrottle(driver.skill)
        vehicle.throttle = ((allowed - speed) * THROTTLE_GAIN).coerceIn(0f, maxThrottle)
        vehicle.brake = ((speed - allowed) * BRAKE_GAIN).coerceIn(0f, 1f)
        vehicle.handBrake = 0f

        val wheelbase = VehicleDriverModel.wheelbase(vehicle.wheels)
        val aim = VehicleDriverModel.aim(line, driver.distance, speed, wheelbase, point)
        val maxAngle = vehicle.maxSteerAngle * steerShare
        val yaw = MotionMath.yawOfRotation(rotation)
        val angle = VehicleDriverModel.wheelAngle(position, yaw, aim, wheelbase, maxAngle)
        vehicle.steering = if (maxAngle > 0f) -angle / maxAngle else 0f
    }

    private fun hold(vehicle: VehicleComponent, speed: Float) {
        vehicle.throttle = 0f
        vehicle.steering = 0f
        vehicle.brake = 1f
        vehicle.handBrake = if (abs(speed) < PARKING_SPEED) 1f else 0f
    }

    private fun pathOf(driver: VehicleDriverComponent): DrivingPathComponent? {
        val active = paths.entities.filter { it.isActiveInHierarchy() }
        if (driver.path.isNotEmpty()) return active.firstOrNull { it.name == driver.path }?.getComponent()
        val candidates = active.mapNotNull { it.getComponent<DrivingPathComponent>() }
        return driver.followed?.takeIf { it in candidates } ?: candidates.minByOrNull(::distanceTo)
    }

    private fun distanceTo(path: DrivingPathComponent): Float {
        val line = path.line ?: return Float.POSITIVE_INFINITY
        return line.pointAt(line.nearest(position), point).distance(position)
    }

    /** Follows the vehicle along [line] from where it was, so that it does not jump to a stretch of road close by. */
    private fun locate(driver: VehicleDriverComponent, line: DrivingLine, halfWidth: Float) {
        val same = driver.line === line
        driver.line = line
        val near = line.nearest(position, driver.distance, min(TRACKING_REACH, line.length / 4f))
        if (!same || line.pointAt(near, point).distance(position) > halfWidth + LOST_MARGIN) {
            driver.distance = line.nearest(position)
            return
        }
        val moved = near - driver.distance
        if (line.loop && moved < -line.length / 2f) driver.lap++
        if (line.loop && moved > line.length / 2f) driver.lap--
        driver.distance = near
    }

    private fun readGrip(driver: VehicleDriverComponent, vehicle: VehicleComponent) {
        var total = 0f
        var count = 0
        for (wheel in vehicle.wheelStates) {
            if (!wheel.grounded) continue
            total += wheel.sideGrip
            count++
        }
        if (count == 0) {
            if (driver.grip == 0f) driver.grip = FIRST_GRIP
            return
        }
        val grip = (total / count).coerceAtLeast(MIN_GRIP)
        driver.grip = if (driver.grip == 0f) grip else driver.grip + (grip - driver.grip) * GRIP_SHARE
    }

    /** Share of the steering angle the driver assists leave at [speed]. */
    private fun steerShare(go: GameObject, speed: Float): Float {
        val assists = go.getComponent<VehicleDriveComponent>()?.takeIf { it.enabled } ?: return 1f
        return LinearCurves.value(assists.config.steerSpeedCurve, abs(speed))
    }

    private companion object {
        /** Throttle and brake for each m/s under or over the allowed speed. */
        const val THROTTLE_GAIN = 1f
        const val BRAKE_GAIN = 0.5f

        const val PARKING_SPEED = 1f
        const val ARRIVED_WITHIN = 2f

        /** Metres of line searched on each side of the last place. */
        const val TRACKING_REACH = 12f

        /** Metres beside the road from which the whole line is searched: it was moved or is far off the road. */
        const val LOST_MARGIN = 10f

        /** Grip, in g, assumed in the air before the first contact, and the least it reckons with. */
        const val FIRST_GRIP = 0.7f
        const val MIN_GRIP = 0.02f

        /** Share of a change in grip taken over each step, so that one wheel on the kerb does not touch the brakes. */
        const val GRIP_SHARE = 0.1f
    }
}
