package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.data.EditorShortcut
import com.pafoid.skate.editor.imgui.MenuAction

object EditorActions {
    const val WINDOW_SHOW = "window.show"
    const val WINDOW_HIDE = "window.hide"
    const val GIZMO = "viewport.gizmo"
    const val VCS_FETCH = "vcs.fetch"
    const val CREATE_EMPTY = "create.empty"
    const val CREATE_CAMERA = "create.camera"
    const val CREATE_DRIVING_PATH = "create.driving_path"
    const val CREATE_PREFAB = "edit.create_prefab"
    const val CREATE_EMPTY_CHILD = "hierarchy.create_empty_child"
    const val GROUP_3D = "create.3d"
    const val CREATE_3D_TEXT = "$GROUP_3D.text"
    const val GROUP_LIGHT = "create.light"
    const val GROUP_UI = "create.ui"
    const val GROUP_PREFAB = "create.prefab"

    val all: List<EditorAction> =
        ViewActions.windows + ViewActions.play + ViewActions.viewport + ViewActions.vcs +
            EditActions.edit + EditActions.scene + EditActions.create

    private val byId: Map<String, EditorAction> = all.associateBy { it.id }

    fun find(id: String): EditorAction? = byId[id]

    fun get(id: String): EditorAction = byId[id] ?: throw ActionFailure("No action '$id'")

    fun group(prefix: String): List<EditorAction> = all.filter { it.id.startsWith("$prefix.") }

    val searchable: List<EditorAction> get() = all.filter { it.searchable }

    val withShortcuts: List<EditorAction> get() = all.filter { it.shortcuts.isNotEmpty() }

    fun byShortcut(shortcut: EditorShortcut): EditorAction? = all.firstOrNull { shortcut in it.shortcuts }

    fun operationOf(id: String): String? = EditActions.operations[id]

    fun run(id: String, ctx: ActionContext = ActionContext()) = run(get(id), ctx)

    fun run(action: EditorAction, ctx: ActionContext = ActionContext()) {
        if (!action.enabled(ctx)) throw ActionFailure("'${action.id}' cannot run now")
        action.run(ctx)
    }

    fun runIfEnabled(id: String, ctx: ActionContext = ActionContext()): Boolean {
        val action = get(id)
        if (!action.enabled(ctx)) return false
        action.run(ctx)
        return true
    }

    fun menuAction(id: String, ctx: ActionContext = ActionContext()): MenuAction? {
        val action = find(id) ?: return null
        return MenuAction(action.enabled(ctx), action.checked(ctx)) { runIfEnabled(id, ctx) }
    }
}
