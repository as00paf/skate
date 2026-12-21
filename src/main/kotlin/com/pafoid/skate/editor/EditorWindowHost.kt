package com.pafoid.skate.editor

import com.pafoid.skate.editor.operations.EditorUiHost
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.UiAction
import com.pafoid.skate.editor.ui.actions.ActionContext
import com.pafoid.skate.editor.ui.actions.ActionFailure
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.handlers.PlayModeHandler
import com.pafoid.skate.engine.core.StringManager
import kotlinx.serialization.json.JsonObject

/** The editor operations' view of the running window: its Play and its [EditorActions]. */
class EditorWindowHost(
    private val strings: StringManager,
    private val playMode: PlayModeHandler,
) : EditorUiHost {
    override fun play(frames: Int, dt: Float) {
        if (!playMode.playFrames(frames, dt)) {
            throw OpFailure("Play cannot start (no scene, a prefab stage, or Play already runs)")
        }
    }

    override fun action(id: String, args: JsonObject) {
        if (EditorActions.find(id) == null) throw OpFailure("No action '$id' (editor.actions lists them)")
        try {
            EditorActions.run(id, ActionContext(args = args))
        } catch (e: ActionFailure) {
            throw OpFailure("$id: ${e.message}").apply { initCause(e) }
        }
    }

    override fun actions(): List<UiAction> {
        val ctx = ActionContext()
        return EditorActions.all.map { action ->
            UiAction(
                id = action.id,
                label = strings.getString(action.labelKey),
                enabled = runCatching { action.enabled(ctx) }.getOrDefault(false),
                shortcut = action.shortcut?.display()?.takeIf { action.shortcut?.combo()?.isBound == true },
                params = action.params,
                operation = EditorActions.operationOf(action.id),
            )
        }
    }
}
