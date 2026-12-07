package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.events.SceneAction.RenameRequested
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.type.ImString

private const val INPUT_FLAGS = ImGuiInputTextFlags.AutoSelectAll or ImGuiInputTextFlags.EnterReturnsTrue

/**
 * The rename request for [scene] with the name the user [entered] (EDT-141), or null when there is nothing to send:
 * a blank or unchanged name, or a prefab stage (named after its `.prefab`, EDT-140).
 */
fun sceneRenameRequest(scene: Scene, entered: String): RenameRequested? {
    val name = entered.trim()
    if (name.isEmpty() || name == scene.name || scene.prefabSource != null) return null
    return RenameRequested(scene, name)
}

/**
 * Asks for a scene's new name (EDT-141): the scene tab's Rename and the Rename scene search action. Before, both sent
 * the current name, which the rename handler ignores, so nothing happened.
 */
class RenameSceneModal(strings: StringManager, private val eventSystem: EventSystem) : EditorModal(strings, Icons.EDIT) {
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

    /** The scene the prompt is open for (null once answered). */
    internal val target: Scene? get() = scene

    /** What Rename runs: sends the rename of [target] to [entered]; false when there is nothing to send. */
    internal fun submit(entered: String): Boolean {
        val request = scene?.let { sceneRenameRequest(it, entered) } ?: return false
        eventSystem.publish(request)
        scene = null
        return true
    }

    override fun buttons() = listOf(
        FooterButton("btn.cancel", FooterButton.Role.CANCEL) { scene = null },
        FooterButton("dialog.scene.rename_confirm", FooterButton.Role.PRIMARY, enabled = scene?.let { sceneRenameRequest(it, name.get()) } != null) {
            submit(name.get())
        },
    )
}
