package com.pafoid.skate.editor.imgui

import imgui.ImGui
import imgui.type.ImString
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class EditorInteractionTest {
    @JvmField
    @RegisterExtension
    val imgui = ImGuiTestHarness.PerTest()

    private fun frame(content: () -> Unit = {}): Boolean {
        ImGui.newFrame()
        content()
        val active = EditorInteraction.active
        ImGui.render()
        return active
    }

    @Test
    fun NothingHeldOrOpen_IsNotAnInteraction() {
        assertFalse(frame())
    }

    @Test
    fun AHeldMouseButton_IsAnInteractionUntilItIsReleased() {
        ImGui.getIO().addMouseButtonEvent(0, true)
        assertTrue(frame())
        ImGui.getIO().addMouseButtonEvent(0, false)
        assertFalse(frame())
    }

    @Test
    fun AnOpenModal_IsAnInteraction() {
        val modal = { open: Boolean ->
            if (open) ImGui.openPopup("Modal")
            if (ImGui.beginPopupModal("Modal")) {
                if (!open) ImGui.closeCurrentPopup()
                ImGui.endPopup()
            }
        }
        assertTrue(frame { modal(true) })
        frame { modal(false) }
        assertFalse(frame())
    }

    @Test
    fun ATextFieldBeingEdited_IsAnInteraction() {
        val text = ImString("name")
        val field = {
            ImGui.begin("Window")
            ImGui.setKeyboardFocusHere()
            ImGui.inputText("Name", text)
            ImGui.end()
        }
        frame(field)
        frame(field)
        assertTrue(frame(field))
    }
}
