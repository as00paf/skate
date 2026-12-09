package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleWheelComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.toDegreesF
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

/**
 * Places the wheel visuals of a vehicle (PHY-61): each direct child with a [VehicleWheelComponent] gets its local
 * Transform from its wheel's [WheelConfig] and the [WheelState] the last physics step left, on every backend (Bullet
 * and Simple fill the states through `RaycastVehicleSolver`, Jolt natively).
 */
object VehicleWheelVisuals {
    private val rest = Quaternionf()
    private val rotation = Quaternionf()
    private val euler = Vector3f()

    /** Places the wheel children of [chassis]; a wheel with no state yet (before the first step) is left as is. */
    fun place(chassis: GameObject, vehicle: VehicleComponent) {
        val states = vehicle.wheelStates
        if (states.isEmpty()) return
        val parentScale = chassis.getComponent<Transform>()?.scale
        for (child in chassis.children) {
            val visual = child.getComponent<VehicleWheelComponent>() ?: continue
            val config = vehicle.wheels.getOrNull(visual.wheel) ?: continue
            val state = states.getOrNull(visual.wheel) ?: continue
            val transform = child.getComponent<Transform>() ?: continue
            pose(config, state, visual, parentScale, transform)
        }
    }

    /**
     * Writes into [out] the local pose of [visual] for a wheel [config] in [state], under a parent scaled by
     * [parentScale]. The wheel centre is the suspension's end: [WheelConfig.suspensionMaxLength] less the compression
     * below the mount. Steering turns about +Y (a positive, rightward angle turns toward −X); a forward roll spins about
     * +X.
     */
    fun pose(config: WheelConfig, state: WheelState, visual: VehicleWheelComponent, parentScale: Vector3f?, out: Transform) {
        val compression = if (visual.followSuspension) state.compression else 0f
        val y = config.offset.y - (config.suspensionMaxLength - compression)
        out.translation.set(
            config.offset.x / nonZero(parentScale?.x),
            y / nonZero(parentScale?.y),
            config.offset.z / nonZero(parentScale?.z),
        )
        val r = visual.restRotation
        rest.rotationXYZ(r.x.toRadiansF(), r.y.toRadiansF(), r.z.toRadiansF())
        rotation.identity()
        if (visual.followSteering) rotation.rotateY(-state.steerAngle)
        if (visual.spin) rotation.rotateX(state.rotationAngle)
        rotation.mul(rest).normalize().getEulerAnglesXYZ(euler)
        out.rotation.set(euler.x.toDegreesF(), euler.y.toDegreesF(), euler.z.toDegreesF())
    }

    private fun nonZero(s: Float?): Float = if (s == null || abs(s) < 1e-6f) 1f else s
}
