package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.GameObjectRef
import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Serializable

@Serializable
data class SpotCameraTuning(
    @field:GameObjectRef var cameraName: String = "SpotCamera",
    var spotTag: String = "CameraSpot",
    /** Metres. */
    @field:Range(min = 0.0) var minDistance: Float = 3f,
    @field:Range(min = 0.0) var maxDistance: Float = 9f,
    /** 1/s. */
    @field:Range(min = 0.0) var followSharpness: Float = 3f,
    /** Metres above the rider's feet. */
    var aimHeight: Float = 1f,
)
