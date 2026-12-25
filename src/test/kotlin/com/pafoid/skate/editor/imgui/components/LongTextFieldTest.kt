package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.render.text.WorldTextComponent
import imgui.ImGui
import imgui.flag.ImGuiKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LongTextFieldTest {
    private val long = "é".repeat(2500) + "a".repeat(2499) + "z"
    private var field = 0f to 0f

    private fun keepLastItem() {
        val x = ImGui.getItemRectMinX() + ImGui.getItemRectMaxX()
        val y = ImGui.getItemRectMinY() + ImGui.getItemRectMaxY()
        field = x / 2f to y / 2f
    }

    private fun editable(type: Class<*>, name: String) = type.getDeclaredField(name).also { it.isAccessible = true }

    private fun FieldRig.editEnd() {
        clickAt(field.first, field.second)
        key(ImGuiKey.End)
        key(ImGuiKey.Backspace)
        type("àç")
        clickElsewhere()
    }

    @Test
    fun ComponentTextField_LongTextWithAccents_KeepsEveryCharacter() {
        val text = WorldTextComponent().also { it.text = long }
        val multiline = editable(WorldTextComponent::class.java, "text")
        FieldRig(text) { StringFields.imgui(it, text, multiline, "Text"); keepLastItem() }.use { it.editEnd() }
        assertEquals(long.dropLast(1) + "àç", text.text)

        val destructible = DestructibleComponent().also { it.surface = long }
        val oneLine = editable(DestructibleComponent::class.java, "surface")
        FieldRig(destructible) {
            StringFields.imgui(it, destructible, oneLine, "Surface")
            keepLastItem()
        }.use { it.editEnd() }
        assertEquals(long.dropLast(1) + "àç", destructible.surface)
    }

    @Test
    fun ListTextField_LongTextWithAccents_KeepsEveryCharacter() {
        var items = listOf("first", long)
        FieldRig(InputStateComponent()) { engine ->
            ImGui.setNextItemOpen(true)
            StringListEditor.draw(engine, "items", "Items", null, items)?.let { items = it }
            StringListEditor.lastRects["items.1.value"]?.let { r -> field = (r[0] + r[2]) / 2f to (r[1] + r[3]) / 2f }
        }.use { it.editEnd() }
        assertEquals(listOf("first", long.dropLast(1) + "àç"), items)
    }
}
