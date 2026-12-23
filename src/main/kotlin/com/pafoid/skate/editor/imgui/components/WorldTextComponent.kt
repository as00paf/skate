package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.ui.UiTextArgs
import imgui.ImGui

private const val PREVIEW = "component.WorldTextComponent.preview"

data class WorldTextPreview(val text: String, val missingKeys: List<String>) {
    companion object {
        fun of(component: WorldTextComponent, strings: StringManager): WorldTextPreview {
            if (component.key.isEmpty()) return WorldTextPreview(component.text, emptyList())
            val keys = listOf(component.key) + component.args.mapNotNull(UiTextArgs::keyOf)
            return WorldTextPreview(
                UiTextArgs.text(strings, component.key, component.args),
                keys.distinct().filterNot(strings::hasString),
            )
        }
    }
}

fun WorldTextComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    val preview = WorldTextPreview.of(this, engine.gameStrings)
    MImGui.row(strings.getString(PREVIEW), "preview", key = PREVIEW) {
        MImGui.wrappedText(preview.text.ifBlank { strings.getString("$PREVIEW.empty") })
        Tooltips.showIfPresent(strings, "$PREVIEW${Tooltips.SUFFIX}")
    }
    ImGui.pushTextWrapPos(0f)
    preview.missingKeys.forEach { MImGui.warningText(strings.getString("$PREVIEW.missing_key", it)) }
    ImGui.popTextWrapPos()
    reflectedImgui(engine)
}
