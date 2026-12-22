package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.type.ImString

private const val INPUT_FLAGS = ImGuiInputTextFlags.AutoSelectAll or ImGuiInputTextFlags.EnterReturnsTrue

/**
 * The new name for [scene] from what the user [entered], or null when there is nothing to rename: a blank or unchanged
 * name, or a prefab stage (named after its `.prefab`).
 */
fun sceneRename(scene: Scene, entered: String): String? {
    val name = entered.trim()
    if (name.isEmpty() || name == scene.name || scene.prefabSource != null) return null
    return name
}

class RenameSceneModal(strings: StringManager) : EditorModal(strings, Icons.EDIT) {
    private val name = ImString(128)
    private var scene: Scene? = null
    private var focusName = false

    override val titleKey = "dialog.scene.rename_title"

    fun show(target: Scene) {
        scene = target
        name.set(target.name)
        focusName = true
        open()
    }

    override fun content() {
        if (focusName) {
            ImGui.setKeyboardFocusHere()
            focusName = false
        }
        ImGui.setNextItemWidth(-1f)
        // The name starts selected, and Enter in the field renames (the footer's Enter waits for the field to let go).
        val entered = ImGui.inputTextWithHint("##scene_rename_name", strings.getString("dialog.scene.rename_hint"), name, INPUT_FLAGS)
        if (entered && submit(name.get())) ImGui.closeCurrentPopup()
    }

    internal val target: Scene? get() = scene

    internal fun submit(entered: String): Boolean {
        val target = scene
        val newName = target?.let { sceneRename(it, entered) } ?: return false
        EditorViews.scenes.rename(target, newName)
        scene = null
        return true
    }

    override fun buttons() = listOf(
        FooterButton("btn.cancel", FooterButton.Role.CANCEL) { scene = null },
        FooterButton("dialog.scene.rename_confirm", FooterButton.Role.PRIMARY, enabled = scene?.let { sceneRename(it, name.get()) } != null) {
            submit(name.get())
        },
    )
}
