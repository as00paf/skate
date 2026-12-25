package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.type.ImString

internal class NameField(strings: StringManager) : ObjectTextField(strings, "lbl.name") {
    override fun read(gameObject: GameObject): String = gameObject.name

    override fun commit(gameObject: GameObject, value: String) = EditorViews.objects.rename(gameObject, value)

    override fun input(gameObject: GameObject, text: ImString) {
        ImGui.inputText("##name_input${gameObject.uId}", text, ImGuiInputTextFlags.AutoSelectAll)
    }
}
