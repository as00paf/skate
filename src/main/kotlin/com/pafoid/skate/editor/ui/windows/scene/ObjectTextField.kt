package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.textBuffer
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import imgui.ImGui
import imgui.type.ImString

internal abstract class ObjectTextField(protected val strings: StringManager, private val labelKey: String) {
    private val text = textBuffer()
    private var editing: GameObject? = null

    protected abstract fun read(gameObject: GameObject): String

    protected abstract fun commit(gameObject: GameObject, value: String)

    protected abstract fun input(gameObject: GameObject, text: ImString)

    fun leaveUnless(shown: GameObject?, scene: Scene?) {
        val edited = editing ?: return
        if (edited === shown) return
        editing = null
        val inScene = generateSequence(edited) { it.parent }.any { it === scene }
        if (inScene) commit(edited, text.get())
    }

    fun render(gameObject: GameObject) {
        if (editing == null) text.set(read(gameObject))
        ImGui.text(strings.getString(labelKey))
        ImGui.sameLine()
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX())
        input(gameObject, text)
        val committed = ImGui.isItemDeactivatedAfterEdit()
        editing = gameObject.takeIf { ImGui.isItemActive() }
        UiProbe.item(labelKey, strings.getString(labelKey), value = text.get())
        Tooltips.showIfPresent(strings, Tooltips.keyFor(labelKey))
        if (committed) commit(gameObject, text.get())
    }
}
