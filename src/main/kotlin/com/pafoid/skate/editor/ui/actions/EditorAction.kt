package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.data.EditorShortcut
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector3f

@Suppress("LongParameterList") // a table row: most actions set two or three of the named fields
class EditorAction(
    val id: String,
    val labelKey: String,
    val icon: String = "",
    val keywords: List<String> = emptyList(),
    val descriptionKey: String? = null,
    val shortcuts: List<EditorShortcut> = emptyList(),
    val inPlay: Boolean = false,
    val params: Map<String, String> = emptyMap(),
    val enabled: (ActionContext) -> Boolean = { true },
    val checked: (ActionContext) -> Boolean = { false },
    val run: (ActionContext) -> Unit,
) {
    val shortcut: EditorShortcut? get() = shortcuts.firstOrNull()

    val searchable: Boolean get() = descriptionKey != null

    override fun toString() = id
}

class ActionFailure(message: String) : RuntimeException(message)

class ActionContext(
    val target: MenuTarget? = null,
    val args: JsonObject = JsonObject(emptyMap()),
    val textInputActive: Boolean = false,
    val viewportFocused: Boolean = false,
) {
    val engine: Engine get() = EditorViews.engine ?: throw ActionFailure("No editor is running")

    val session: EditorSession get() = EditorViews.session ?: throw ActionFailure("No editor session")

    val windows: WindowControls get() = EditorViews.windows
    val play: PlayControls get() = EditorViews.play
    val replay: ReplayControls get() = EditorViews.replay
    val viewport: ViewportControls get() = EditorViews.viewport
    val vcs: VcsControls get() = EditorViews.vcs

    val place: Vector3f? get() = target?.place

    val sceneOrNull: Scene? get() = target?.scene ?: EditorViews.engine?.sceneManager?.currentScene

    val scene: Scene get() = sceneOrNull ?: throw ActionFailure("No scene is open")

    fun requireScene(): Scene = scene

    val selectedOrNull: GameObject? get() = sceneOrNull?.selectedGameObject

    val selected: GameObject get() = selectedOrNull ?: throw ActionFailure("Nothing is selected")

    fun string(name: String): String =
        args[name]?.jsonPrimitive?.contentOrNull ?: throw ActionFailure("Missing argument '$name'")

    fun stringOrNull(name: String): String? = args[name]?.jsonPrimitive?.contentOrNull
}

data class MenuTarget(val scene: Scene?, val parent: GameObject? = null, val place: Vector3f? = null)
