package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.GameObjectRef
import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Serializable

/** Spot camera that follows a rider from the nearest zone spot (`SpotCameraSystem`). */
@Serializable
data class SpotCameraTuning(
    /** Scene object name of the camera driven from the spots. */
    @field:GameObjectRef var cameraName: String = "SpotCamera",
    /** [GameObject.tag] of the spot markers (one per park zone). */
    var spotTag: String = "CameraSpot",
    /** Horizontal distance kept to the rider, in metres. */
    @field:Range(min = 0.0) var minDistance: Float = 3f,
    @field:Range(min = 0.0) var maxDistance: Float = 9f,
    /** How fast the camera catches up, in 1/s. */
    @field:Range(min = 0.0) var followSharpness: Float = 3f,
    /** Height above the rider's feet it aims at, in metres. */
    var aimHeight: Float = 1f,
)
