package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.operations.isValidSceneName
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.type.ImString

fun sceneRename(scene: Scene, entered: String): String? {
    val name = entered.trim()
    if (name.isEmpty() || name == scene.name || scene.prefabSource != null) return null
    return name.takeIf(::isValidSceneName)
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
        val hint = strings.getString("dialog.scene.rename_hint")
        val entered = EnterField.input("##scene_rename_name", name, hint, ImGuiInputTextFlags.AutoSelectAll)
        val typed = name.get().trim()
        if (typed.isNotEmpty() && !isValidSceneName(typed)) {
            MImGui.errorText("${Icons.WINDOW_CLOSE} ${strings.getString("dialog.scene.rename_invalid")}")
            focusName = entered
        }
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
