package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.gameplay.vehicle.VehicleDriveConfig
import com.pafoid.skate.engine.gameplay.vehicle.VehicleDriveModel
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

/**
 * Driver assists for the [VehicleComponent] on the same object. Game code keeps setting the vehicle's inputs;
 * the assists change only what the wheels get. Without this component the inputs reach the wheels as they are.
 */
@Serializable
data class VehicleDriveComponent(
    val config: VehicleDriveConfig = VehicleDriveConfig(),
) : Component() {
    @Transient @JvmTransient
    internal val model = VehicleDriveModel()
}
