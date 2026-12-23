package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import imgui.ImGui
import imgui.type.ImString

private const val MAX_TAG_LENGTH = 128

internal class TagField(private val strings: StringManager) {
    private val text = ImString(MAX_TAG_LENGTH)
    private var editing: GameObject? = null

    fun leaveUnless(shown: GameObject?, scene: Scene?) {
        val edited = editing ?: return
        if (edited === shown) return
        editing = null
        val inScene = generateSequence(edited) { it.parent }.any { it === scene }
        if (inScene) EditorViews.objects.setTag(edited, text.get())
    }

    fun render(gameObject: GameObject) {
        if (editing == null) text.set(gameObject.tag)
        ImGui.text(strings.getString("lbl.tag"))
        ImGui.sameLine()
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX())
        ImGui.inputTextWithHint("##tag_input${gameObject.uId}", strings.getString("lbl.tag.hint"), text)
        val committed = ImGui.isItemDeactivatedAfterEdit()
        editing = gameObject.takeIf { ImGui.isItemActive() }
        UiProbe.item("lbl.tag", strings.getString("lbl.tag"), value = text.get())
        Tooltips.show(strings, Tooltips.keyFor("lbl.tag"))
        if (committed) EditorViews.objects.setTag(gameObject, text.get())
    }
}
