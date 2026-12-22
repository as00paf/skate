package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import imgui.ImGui

class DeleteObjectsConfirmation {
    class Request(val gameObject: GameObject, val scene: Scene)

    private val requests = mutableListOf<Request>()

    val pending: List<Request> get() = requests

    fun request(gameObject: GameObject, scene: Scene) {
        if (requests.any { it.gameObject === gameObject || isAncestor(it.gameObject, gameObject) }) return
        requests.removeAll { isAncestor(gameObject, it.gameObject) }
        requests += Request(gameObject, scene)
    }

    fun confirm(): List<Request> = requests.toList().also { requests.clear() }

    fun cancel() = requests.clear()

    fun message(): Pair<String, List<Any>> {
        val children = requests.sumOf { descendantCount(it.gameObject) }
        val single = requests.singleOrNull()
        return when {
            single != null && children == 0 -> "dialog.delete_objects.one" to listOf(single.gameObject.name)
            single != null -> "dialog.delete_objects.one_with_children" to listOf(single.gameObject.name, children)
            else -> "dialog.delete_objects.many" to listOf(requests.size, children)
        }
    }

    companion object {
        fun descendantCount(gameObject: GameObject): Int = gameObject.persistentChildren.sumOf { 1 + descendantCount(it) }

        private fun isAncestor(ancestor: GameObject, of: GameObject): Boolean {
            var node = of.parent
            while (node != null) {
                if (node === ancestor) return true
                node = node.parent
            }
            return false
        }
    }
}

/**
 * Deleting an object asks first, whatever the path: the Hierarchy and Viewport menus, the Delete key, Search Anywhere.
 */
class DeleteObjectsDialog(
    strings: StringManager,
    /** Filled by `ObjectControls.delete` (SceneObjects), which passes the whole selection of the object. */
    val confirmation: DeleteObjectsConfirmation = DeleteObjectsConfirmation(),
) : EditorModal(strings, Icons.TRASH) {

    override val titleKey: String
        get() = if (confirmation.pending.size == 1) "dialog.delete_objects.title_one" else "dialog.delete_objects.title"

    override val wantsOpen: Boolean get() = confirmation.pending.isNotEmpty()

    override fun content() {
        if (confirmation.pending.isEmpty()) {
            ImGui.closeCurrentPopup()
            return
        }
        val (key, args) = confirmation.message()
        ImGui.pushTextWrapPos(ImGui.getFontSize() * 28f)
        ImGui.textWrapped(strings.getString(key, *args.toTypedArray()))
        ImGui.spacing()
        ImGui.textDisabled(strings.getString("dialog.delete_objects.undo_hint", EditorShortcuts.UNDO.display()))
        ImGui.popTextWrapPos()
    }

    override fun buttons() = listOf(
        FooterButton("btn.cancel", FooterButton.Role.CANCEL) { confirmation.cancel() },
        FooterButton("dialog.delete_objects.delete", FooterButton.Role.DANGER) {
            // One undo step for everything confirmed together.
            confirmation.confirm().groupBy { it.scene }.forEach { (scene, requests) ->
                EditorViews.objects.deleteNow(requests.map { it.gameObject }, scene)
            }
        },
    )
}
