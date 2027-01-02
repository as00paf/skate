package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverState
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.vehicle.DrivingLine
import com.pafoid.skate.engine.gameplay.vehicle.pointBeside
import com.pafoid.skate.engine.scripting.api.ScriptDrivingPath
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptVehicleDriver
import org.joml.Vector3f

internal class VehicleDriverFacade(
    private val driver: VehicleDriverComponent,
    private val go: GameObject,
    private val env: ScriptFacadeEnv,
) : ScriptVehicleDriver {
    override var skill: Float
        get() = driver.skill
        set(value) { if (value.isFinite()) driver.skill = value.coerceIn(0f, 1f) }

    override var driving: Boolean
        get() = driver.driving
        set(value) { driver.driving = value }

    override var path: ScriptEntity?
        get() = (driver.followed?.gameObject ?: named(go, driver.drivingPath))?.let { ScriptEntityImpl(it, env) }
        set(value) {
            driver.drivingPath = value?.name.orEmpty()
            driver.followed = null
        }

    override var lap: Int
        get() = driver.lap
        set(value) = driver.countFrom(value)

    override val distance: Float get() = driver.distance

    override fun putBack(): Boolean {
        if (!driver.enabled || driver.state == VehicleDriverState.NO_PATH) return false
        driver.recovery.askToBePutBack()
        return true
    }
}

internal class DrivingPathFacade(private val path: DrivingPathComponent) : ScriptDrivingPath {
    private val line: DrivingLine?
        get() {
            path.refresh()
            return path.line
        }

    override val length: Float get() = line?.length ?: 0f

    override fun distanceAt(position: Vector3f): Float? =
        if (position.isFinite()) line?.nearest(position) else null

    override fun pointAt(distance: Float, offset: Float): Vector3f? =
        if (distance.isFinite() && offset.isFinite()) line?.pointBeside(distance, -offset) else null

    override fun directionAt(distance: Float): Vector3f? =
        if (distance.isFinite()) line?.let { MotionMath.directionOfYaw(it.yawAt(distance)) } else null
}
