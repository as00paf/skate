package com.pafoid.skate.engine.events

import com.pafoid.skate.engine.ecs.Scene
import java.io.File

sealed class SceneAction(eventName: String) : Event(eventName) {
    data class Created(val scene: Scene) : SceneAction("scene.action.created")

    data class Opened(val scene: Scene) : SceneAction("scene.action.scene_opened")
    data class OpenFailed(val reason: String) : SceneAction("scene.action.open_failed")

    data class Closing(val scene: Scene) : SceneAction("scene.action.scene_closing")
    data class Closed(val scene: Scene) : SceneAction("scene.action.scene_closed")

    data class Saved(val scene: Scene) : SceneAction("scene.action.scene_saved")
    /** [reason] names the file. Published on the main thread. */
    data class SaveFailed(val scene: Scene, val file: File, val reason: String) : SceneAction("scene.action.save_failed")

    data class Renamed(val scene: Scene, val oldName: String, val newName: String) :
        SceneAction("scene.action.scene_renamed")

    data class Changed(val scene: Scene) : SceneAction("scene.action.scene_changed")
}
