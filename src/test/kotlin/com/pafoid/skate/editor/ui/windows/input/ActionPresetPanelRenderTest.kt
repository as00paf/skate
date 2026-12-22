package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.RawInput
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class ActionPresetPanelRenderTest {
    @AfterEach
    fun resetEditorViews() = EditorViews.reset()

    private val undo = UndoRedoManager(EventSystem(), mockk(relaxed = true))
    private val session = EditorSession(mockk(relaxed = true), mockk(relaxed = true), undo)
    private val map = ActionMap()
    private lateinit var panel: ActionBindingsPanel

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    @BeforeEach
    fun setup() {
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg() }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg() }
        EditorViews.session = session
        ActionPresets.register(Interaction.PRESET, Interaction::bindDefaults)
        ActionPresets.applyTo(map)
        panel = ActionBindingsPanel(strings, { map }, mockk<RawInput>(relaxed = true), { null })
        frames()
    }

    private fun frames(n: Int = 2) = repeat(n) {
        ImGuiTestHarness.windowFrame("Key Bindings", 20f, 20f, width = 900f, height = 700f) {
            panel.render()
        }
    }

    @Test
    fun PresetPanel_PickTheInteractionPresetThenAllActions() {
        assertTrue(Interaction.PRESET in panel.presetFilter.presetIds())
        panel.presetFilter.select(Interaction.PRESET)
        frames()
        assertEquals(Interaction.PRESET, panel.presetFilter.selected)
        assertEquals(listOf(Interaction.ACTION), panel.presetFilter.resetIds(map))
        panel.presetFilter.select(PRESET_FILTER_ALL)
        frames()
        assertEquals(0, undo.getUndoCount(), "picking a preset changes no binding")
    }
}
