package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiMouseButton
import imgui.type.ImString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class DialogOpenedByInputTest {
    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest()

    private val strings = keyStrings(mutableListOf())
    private val events = EventSystem()
    private val errors = ErrorDialog(events, strings)
    private val search = ImString(64)
    private var focusSearch = true

    private class Form(strings: StringManager) : EditorDialog("window.test_form", strings) {
        override fun content() = Unit
    }

    private class SettingsForm(strings: StringManager) : EditorDialog("window.test_settings", strings) {
        val text = ImString(64)
        var focusField = true
        var saved = false

        override val enterStaysInField: Boolean get() = true

        override fun footerButtons() = listOf(FooterButton("btn.ok", FooterButton.Role.PRIMARY) { saved = true })

        override fun content() {
            if (focusField) ImGui.setKeyboardFocusHere()
            focusField = false
            ImGui.inputText("##field", text)
        }
    }

    private fun fail() = events.publish(EditorError("error.dialog.title", "The branch was not switched"))

    private fun searchFrame() = ImGuiTestHarness.frame {
        ImGui.begin("Search")
        if (focusSearch) ImGui.setKeyboardFocusHere()
        focusSearch = false
        if (EnterField.input("##search", search)) fail()
        ImGui.end()
        errors.render()
    }

    private fun key(key: Int, down: Boolean) = ImGui.getIO().addKeyEvent(key, down)

    @Test
    fun AnErrorRaisedByEnter_StaysWhileTheKeyIsHeld_AndTheNextEnterClosesIt() {
        repeat(3) { searchFrame() }
        key(ImGuiKey.Enter, true)
        repeat(HELD_FRAMES) { searchFrame() }
        assertNotNull(errors.queue.current)

        key(ImGuiKey.Enter, false)
        repeat(3) { searchFrame() }
        assertNotNull(errors.queue.current)

        key(ImGuiKey.Enter, true)
        repeat(2) { searchFrame() }
        assertNull(errors.queue.current)
    }

    @Test
    fun ADialogOpenedByEscape_Stays() {
        val frame = {
            ImGuiTestHarness.frame {
                if (ImGui.isKeyPressed(ImGuiKey.Escape, false) && errors.queue.current == null) fail()
                errors.render()
            }
        }
        repeat(3) { frame() }
        key(ImGuiKey.Escape, true)
        repeat(HELD_FRAMES) { frame() }
        assertNotNull(errors.queue.current)
    }

    @Test
    fun EscapeOnAnError_LeavesTheDialogUnderItOpen() {
        val form = Form(strings)
        val frame = {
            ImGuiTestHarness.frame {
                errors.render()
                form.imgui()
            }
        }
        form.open()
        repeat(3) { frame() }
        fail()
        repeat(3) { frame() }

        key(ImGuiKey.Escape, true)
        repeat(HELD_FRAMES) { frame() }
        assertNull(errors.queue.current)
        assertTrue(form.isOpen.get())

        key(ImGuiKey.Escape, false)
        repeat(2) { frame() }
        key(ImGuiKey.Escape, true)
        repeat(2) { frame() }
        assertFalse(form.isOpen.get())
    }

    @Test
    fun EnterInASettingsField_ConfirmsTheField_AndTheNextEnterPressesOk() {
        val form = SettingsForm(strings)
        val frame = { ImGuiTestHarness.frame { form.imgui() } }
        form.open()
        repeat(4) { frame() }
        ImGui.getIO().addInputCharacter('7'.code)
        repeat(2) { frame() }

        key(ImGuiKey.Enter, true)
        repeat(HELD_FRAMES) { frame() }
        assertEquals("7", form.text.get())
        assertFalse(form.saved)
        assertTrue(form.isOpen.get())

        key(ImGuiKey.Enter, false)
        repeat(2) { frame() }
        key(ImGuiKey.Enter, true)
        repeat(2) { frame() }
        assertTrue(form.saved)
    }

    @Test
    fun ADialogOpenedByADoubleClick_IgnoresTheSecondClickOnItsOwnButton() {
        var pressed = 0
        val button = FooterButton("btn.ok", FooterButton.Role.PRIMARY) { pressed++ }
        var open = false
        val frame = {
            ImGuiTestHarness.frame {
                ImGui.setNextWindowPos(100f, 100f)
                ImGui.setNextWindowSize(300f, 200f)
                if (open) {
                    ImGui.begin("Dialog")
                    DialogFooter.render(strings, listOf(button))
                    ImGui.end()
                } else {
                    ImGui.begin("Opener")
                    if (ImGui.button("Open", 280f, 150f)) open = true
                    ImGui.end()
                }
            }
        }
        val click = {
            for (down in listOf(true, false)) {
                ImGui.getIO().addMouseButtonEvent(ImGuiMouseButton.Left, down)
                repeat(2) { frame() }
            }
        }
        ImGui.getIO().addMousePosEvent(350f, 146f)
        repeat(3) { frame() }
        click()
        assertTrue(open)
        repeat(3) { frame() }
        click()
        assertEquals(0, pressed)

        repeat(HELD_FRAMES) { frame() }
        click()
        assertEquals(1, pressed)
    }

    private companion object {
        const val HELD_FRAMES = 60
    }
}
