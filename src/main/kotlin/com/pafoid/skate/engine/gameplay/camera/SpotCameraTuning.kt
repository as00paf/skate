package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.GameObject
import kotlinx.serialization.Serializable

/** Spot camera that follows a rider from the nearest zone spot (`SpotCameraSystem`). */
@Serializable
data class SpotCameraTuning(
    /** Scene object name of the camera driven from the spots. */
    var cameraName: String = "SpotCamera",
    /** [GameObject.tag] of the spot markers (one per park zone). */
    var spotTag: String = "CameraSpot",
    /** Horizontal distance kept to the rider, in metres. */
    var minDistance: Float = 3f,
    var maxDistance: Float = 9f,
    /** How fast the camera catches up, in 1/s. */
    var followSharpness: Float = 3f,
    /** Height above the rider's feet it aims at, in metres. */
    var aimHeight: Float = 1f,
)
