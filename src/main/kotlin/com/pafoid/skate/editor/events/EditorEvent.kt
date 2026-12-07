package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.events.Event

sealed class EditorEvent(eventName: String) : Event(eventName) {
    // Windows
    object OpenSearch : EditorEvent("editor.open_search")

    /** Asks for [scene]'s new name (EDT-141), shown by the scene tab bar. */
    data class RenameScenePrompt(val scene: Scene) : EditorEvent("editor.rename_scene_prompt")

    // Editor
    object Exit : EditorEvent("editor.exit")
    object Minimize : EditorEvent("editor.minimize")
    object ToggleMaximize : EditorEvent("editor.toggle_maximize")
}