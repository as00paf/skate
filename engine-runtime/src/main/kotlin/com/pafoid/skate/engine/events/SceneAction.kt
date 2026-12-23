package com.pafoid.skate.engine.events

import com.pafoid.skate.engine.ecs.Scene
import java.io.File

sealed class SceneAction(eventName: String) : Event(eventName) {
    data class Created(val scene: Scene) : SceneAction("scene.action.created")
    object CreateRequested : SceneAction("scene.action.create_requested")

    data class Opened(val scene: Scene) : SceneAction("scene.action.scene_opened")
    data class OpenFailed(val reason: String) : SceneAction("scene.action.open_failed")
    data class OpenSceneFile(val sceneFile: File) : SceneAction("scene.action.open_requested")
    object OpenCancelled : SceneAction("scene.action.open_cancelled")
    data class ReopenAllRequested(val scenes: List<Scene>) : SceneAction("scene.action.reopen_all_requested")

    data class Closing(val scene: Scene) : SceneAction("scene.action.scene_closing")
    data class Closed(val scene: Scene) : SceneAction("scene.action.scene_closed")
    data class CloseRequested(val scene: Scene) : SceneAction("scene.action.close_requested")
    data class CloseOthersRequested(val keepScene: Scene) : SceneAction("scene.action.close_others_requested")
    object CloseAllRequested : SceneAction("scene.action.close_all_requested")

    /**
     * [scene]'s file (its `.prefab` for a prefab stage) is written and complete. Published on the main thread, so a
     * scene saved while its project closes may already be closed. A failed save publishes [SaveFailed] or nothing.
     * Every save through `SceneManager.saveScene` and Save As publishes it; Play-mode snapshots are kept in memory and
     * do not. A new scene's first file publishes [Created] only.
     */
    data class Saved(val scene: Scene) : SceneAction("scene.action.scene_saved")
    /** [reason] names the file. Published on the main thread. */
    data class SaveFailed(val scene: Scene, val file: File, val reason: String) : SceneAction("scene.action.save_failed")
    data class SaveRequested(val scene: Scene) : SceneAction("scene.action.save_requested")
    data class SaveAsRequested(val scene: Scene) : SceneAction("scene.action.save_as_requested")

    data class SetTestRequested(val scene: Scene, val test: Boolean) : SceneAction("scene.action.set_test_requested")
    data class DuplicateAsTestRequested(val scene: Scene) : SceneAction("scene.action.duplicate_as_test_requested")

    data class RenameRequested(val scene: Scene, val newName: String) : SceneAction("scene.action.rename_requested")
    data class Renamed(val scene: Scene, val oldName: String, val newName: String) :
        SceneAction("scene.action.scene_renamed")

    object ImportRequested : SceneAction("scene.action.scene_import_requested")

    data class DeleteRequested(val scene: Scene) : SceneAction("scene.action.delete_requested")

    data class Changed(val scene: Scene) : SceneAction("scene.action.scene_changed")
}
