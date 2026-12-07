package com.pafoid.skate.engine.events

import com.pafoid.skate.engine.ecs.Scene
import java.io.File

sealed class SceneAction(eventName: String) : Event(eventName) {
    // Create
    data class Created(val scene: Scene) : SceneAction("scene.action.created")
    object CreateRequested : SceneAction("scene.action.create_requested")

    // Open
    data class Opened(val scene: Scene) : SceneAction("scene.action.scene_opened")
    data class OpenFailed(val reason: String) : SceneAction("scene.action.open_failed")
    data class OpenSceneFile(val sceneFile: File) : SceneAction("scene.action.open_requested")
    object OpenRequested : SceneAction("scene.action.open_requested")
    object OpenCancelled : SceneAction("scene.action.open_cancelled")
    data class ReopenAllRequested(val scenes: List<Scene>) : SceneAction("scene.action.reopen_all_requested")

    // Close
    data class Closing(val scene: Scene) : SceneAction("scene.action.scene_closing")
    data class Closed(val scene: Scene) : SceneAction("scene.action.scene_closed")
    data class CloseRequested(val scene: Scene) : SceneAction("scene.action.close_requested")
    data class CloseOthersRequested(val keepScene: Scene) : SceneAction("scene.action.close_others_requested")
    object CloseAllRequested : SceneAction("scene.action.close_all_requested")

    // Save
    data class Saved(val scene: Scene) : SceneAction("scene.action.scene_saved")
    /** The background write of a saved scene failed (ECS-25); [reason] names the file. Published on the main thread. */
    data class SaveFailed(val scene: Scene, val file: File, val reason: String) : SceneAction("scene.action.save_failed")
    data class SaveRequested(val scene: Scene) : SceneAction("scene.action.save_requested")
    data class SaveAsRequested(val scene: Scene) : SceneAction("scene.action.save_as_requested")

    // Rename
    data class RenameRequested(val scene: Scene, val newName: String) : SceneAction("scene.action.rename_requested")
    data class Renamed(val scene: Scene, val oldName: String, val newName: String) :
        SceneAction("scene.action.scene_renamed")

    // Import
    object ImportRequested : SceneAction("scene.action.scene_import_requested")

    // Delete
    data class DeleteRequested(val scene: Scene) : SceneAction("scene.action.delete_requested")

    // Change
    data class Changed(val scene: Scene) : SceneAction("scene.action.scene_changed")
    object ResetScene : SceneAction("scene.action.reset_scene")
}
