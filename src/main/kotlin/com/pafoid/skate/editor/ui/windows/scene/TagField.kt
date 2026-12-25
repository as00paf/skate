package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import imgui.ImGui
import imgui.type.ImString

internal class TagField(strings: StringManager) : ObjectTextField(strings, "lbl.tag") {
    override fun read(gameObject: GameObject): String = gameObject.tag

    override fun commit(gameObject: GameObject, value: String) = EditorViews.objects.setTag(gameObject, value)

    override fun input(gameObject: GameObject, text: ImString) {
        ImGui.inputTextWithHint("##tag_input${gameObject.uId}", strings.getString("lbl.tag.hint"), text)
    }
}
