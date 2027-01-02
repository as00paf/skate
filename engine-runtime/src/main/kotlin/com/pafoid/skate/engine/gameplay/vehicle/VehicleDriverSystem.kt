package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverState
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.isActiveInHierarchy
import com.pafoid.skate.engine.requireComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.min
import kotlin.reflect.KClass

/**
 * Sets the inputs of every vehicle with a [VehicleDriverComponent] before the physics step reads them. [teleport] moves
 * an object's body to its Transform.
 */
class VehicleDriverSystem(private val teleport: (GameObject) -> Unit) : System() {
    override val phase: SystemPhase get() = SystemPhase.FIXED_UPDATE

    override val runsBefore: List<KClass<out System>> get() = listOf(PhysicsSystem::class)

    private val drivers = query(VehicleDriverComponent::class, VehicleComponent::class, RigidBody3D::class)
    private val vehicles = query(VehicleComponent::class, RigidBody3D::class)
    private val paths = query(DrivingPathComponent::class)

    private class Driven(
        val seen: DrivenVehicle,
        val driver: VehicleDriverComponent,
        val line: DrivingLine,
        val halfWidth: Float,
        val user: RoadUser,
    )

    override fun fixedUpdate(fixedDt: Float) {
        if (drivers.entities.isEmpty()) return
        paths.forEach { it.requireComponent<DrivingPathComponent>().refresh() }
        val seen = vehicles.entities.filter { it.isActiveInHierarchy() }.mapNotNull(::see)
        val driven = seen.mapNotNull(::locate)
        for ((line, racing) in driven.groupBy { it.line }) {
            val racers = racing.map { it.seen }
            val passers = seen.filter { it !in racers }.mapNotNull { onRoad(it, line, racing.first().halfWidth) }
            val users = racing.map { it.user } + passers
            racing.forEach { step(it, users, fixedDt) }
        }
    }

    private fun see(go: GameObject): DrivenVehicle? {
        val vehicle = go.requireComponent<VehicleComponent>().takeIf { it.enabled } ?: return null
        return go.requireComponent<RigidBody3D>().rawBody?.let { DrivenVehicle(go, vehicle, it) }
    }

    /** Where a vehicle without a driver of its own is on [line]; null off the road. */
    private fun onRoad(vehicle: DrivenVehicle, line: DrivingLine, halfWidth: Float): RoadUser? {
        val place = line.nearest(vehicle.position)
        if (line.pointAt(place).distance(vehicle.position) > halfWidth + ROADSIDE) return null
        return vehicle.onRoad(line, place, driver = null)
    }

    /** Finds the driver's path and its place on it; holds the vehicle without one. */
    private fun locate(vehicle: DrivenVehicle): Driven? {
        val driver = vehicle.go.getComponent<VehicleDriverComponent>()?.takeIf { it.enabled } ?: return null
        vehicle.grip?.coerceAtLeast(MIN_GRIP)?.let {
            driver.grip = if (driver.grip == 0f) it else driver.grip + (it - driver.grip) * GRIP_SHARE
        }
        if (driver.grip == 0f) driver.grip = FIRST_GRIP
        val path = pathOf(driver, vehicle.position)
        val line = path?.line
        driver.followed = path
        if (line == null) {
            driver.state = VehicleDriverState.NO_PATH
            vehicle.hold()
        } else {
            follow(driver, vehicle.position, line, path.halfWidth)
        }
        return line?.let { Driven(vehicle, driver, it, path.halfWidth, vehicle.onRoad(it, driver.distance, driver)) }
    }

    private fun pathOf(driver: VehicleDriverComponent, position: Vector3f): DrivingPathComponent? {
        val active = paths.entities.filter { it.isActiveInHierarchy() }
        if (driver.drivingPath.isNotEmpty()) return active.firstOrNull { it.name == driver.drivingPath }?.getComponent()
        val candidates = active.mapNotNull { it.getComponent<DrivingPathComponent>() }
        return driver.followed?.takeIf { it in candidates } ?: candidates.minByOrNull { path ->
            path.line?.let { it.pointAt(it.nearest(position)).distance(position) } ?: Float.POSITIVE_INFINITY
        }
    }

    /** Follows the vehicle along [line] from where it was, so that it does not jump to a stretch of road close by. */
    private fun follow(driver: VehicleDriverComponent, position: Vector3f, line: DrivingLine, halfWidth: Float) {
        val same = driver.line === line
        driver.line = line
        val near = line.nearest(position, driver.distance, min(TRACKING_REACH, line.length / 4f))
        if (!same || line.pointAt(near).distance(position) > halfWidth + LOST_MARGIN) {
            driver.distance = line.nearest(position)
            return
        }
        val moved = near - driver.distance
        if (line.loop && moved < -line.length / 2f) driver.lap++
        if (line.loop && moved > line.length / 2f) driver.lap--
        driver.distance = near
    }

    private fun step(me: Driven, users: List<RoadUser>, dt: Float) {
        val driver = me.driver
        val height = me.seen.position.y - me.line.pointAt(driver.distance).y
        if (me.seen.onItsWheels && abs(me.user.side) < me.halfWidth) {
            driver.recovery.onRoad(driver.distance, driver.lap, height)
        }
        val arrived = !me.line.loop && me.line.length - driver.distance < ARRIVED_WITHIN
        val waits = !driver.driving || arrived
        when (driver.recovery.update(me.seen.position, lost(me, height), waits, dt)) {
            VehicleRecovery.Step.NONE -> Unit
            VehicleRecovery.Step.REVERSE -> {
                driver.state = VehicleDriverState.RECOVERING
                driver.traffic.reset()
                return me.seen.reverse(driver, me.line)
            }
            VehicleRecovery.Step.PUT_BACK -> {
                driver.state = VehicleDriverState.RECOVERING
                me.seen.hold()
                return putBack(me, users, dt)
            }
        }
        if (waits) {
            driver.state = if (driver.driving) VehicleDriverState.ARRIVED else VehicleDriverState.HOLDING
            driver.traffic.reset(me.user.side)
            me.seen.hold()
        } else {
            race(me, users, dt)
        }
    }

    private fun race(me: Driven, users: List<RoadUser>, dt: Float) {
        val driver = me.driver
        val traffic = driver.traffic
        if (driver.state !in RACING) traffic.reset(me.user.side.coerceIn(-me.halfWidth, me.halfWidth))
        val limits = DriverLimits(driver.grip, driver.skill)
        val speed = me.seen.speed
        val free = VehicleDriverModel.allowedSpeed(me.line, driver.distance, traffic.side, speed, limits)
        val tight = VehicleDriverModel.tightBendAhead(me.line, driver.distance, speed, limits.braking)
        traffic.update(me.user, users, RoadAhead(me.line, me.halfWidth, free, limits, tight), dt)
        driver.state = when {
            traffic.passing != null -> VehicleDriverState.PASSING
            traffic.following -> VehicleDriverState.FOLLOWING
            else -> VehicleDriverState.DRIVING
        }
        me.seen.drive(driver, me.line, min(free, traffic.allowedSpeed), limits.maxThrottle)
    }

    private fun lost(me: Driven, height: Float): Boolean {
        val offRoad = abs(me.user.side) > me.halfWidth + LOST_MARGIN || height < -LOST_BELOW
        return me.seen.upright < ON_ITS_SIDE || offRoad && me.driver.recovery.lastPlace != null
    }

    private fun putBack(me: Driven, users: List<RoadUser>, dt: Float) {
        val driver = me.driver
        val last = driver.recovery.lastPlace ?: driver.distance
        val place = me.line.wrap(last - driver.recovery.backOff(dt))
        val position = me.line.pointAt(place)
        val others = users.filter { it !== me.user }
        val taken = others.any { me.line.pointBeside(it.place, it.side).distance(position) < ROOM }
        if (taken) return
        val height = driver.recovery.rideHeight ?: VehicleDriverModel.rideHeight(me.seen.vehicle.wheels)
        val go = me.seen.go
        WorldPose.writeLocal(
            go.requireComponent<Transform>(), WorldPose.parentOf(go), position.add(0f, height, 0f),
            Quaternionf().rotationY(me.line.yawAt(place)),
        )
        val body = go.requireComponent<RigidBody3D>()
        body.linearVelocity = Vector3f()
        body.angularVelocity = Vector3f()
        teleport(go)
        if (driver.recovery.lastPlace != null) driver.lap = driver.recovery.lastLap
        if (place > last) driver.lap--
        driver.distance = place
        driver.traffic.reset()
        driver.recovery.arrivedBack()
    }

    private companion object {
        val RACING = setOf(VehicleDriverState.DRIVING, VehicleDriverState.FOLLOWING, VehicleDriverState.PASSING)

        const val ARRIVED_WITHIN = 2f

        /** Metres of line searched on each side of the last place. */
        const val TRACKING_REACH = 12f

        /** Metres beside or below the road from which a vehicle is no longer on it. */
        const val LOST_MARGIN = 10f
        const val LOST_BELOW = 5f
        const val ROADSIDE = 3f

        /** Height of the up vector under which a vehicle lies on its side or roof. */
        const val ON_ITS_SIDE = 0.3f

        /** Metres to the nearest other vehicle where one is put back. */
        const val ROOM = 6f

        /** Grip, in g, assumed in the air before the first contact, and the least it reckons with. */
        const val FIRST_GRIP = 0.7f
        const val MIN_GRIP = 0.02f

        /** Share of a change in grip taken over each step, so that one wheel on the kerb does not touch the brakes. */
        const val GRIP_SHARE = 0.1f
    }
}
