package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.commands.input.BindingOperation
import com.pafoid.skate.editor.events.KeyBindingsAction
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.RawInput
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/** INP-18, the docs/testing steps on the real Key Bindings › Game actions panel (headless ImGui frames, real presets). */
class ActionPresetPanelRenderTest {
    private val events = EventSystem()
    private val applied = ArrayList<BindingOperation>()
    private val map = ActionMap()
    private lateinit var panel: ActionBindingsPanel

    @BeforeEach
    fun setup() {
        ImGui.createContext()
        val io = ImGui.getIO()
        io.iniFilename = null
        io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
        io.setDisplaySize(1600f, 1000f)
        io.deltaTime = 1f / 60f
        ImGuiStyleManager.invalidate()
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        ImGuiStyleManager.sync("dark")
        val strings = mockk<StringManager>(relaxed = true)
        every { strings.getString(any()) } answers { firstArg() }
        every { strings.getString(any(), *anyVararg()) } answers { firstArg() }
        events.subscribe<KeyBindingsAction.Apply> { applied += it.operation }
        // The engine registers the interaction preset at startup (EngineWiring); apply what is registered, as the engine does.
        ActionPresets.register(Interaction.PRESET, Interaction::bindDefaults)
        ActionPresets.applyTo(map)
        panel = ActionBindingsPanel(strings, events, { map }, mockk<RawInput>(relaxed = true), { null })
        frames()
    }

    @AfterEach
    fun teardown() {
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ImGui.destroyContext()
    }

    private fun frames(n: Int = 2) = repeat(n) {
        ImGui.newFrame()
        ImGui.setNextWindowPos(20f, 20f)
        ImGui.setNextWindowSize(900f, 700f)
        ImGui.begin("Key Bindings")
        panel.render()
        ImGui.end()
        ImGui.render()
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
        assertTrue(applied.isEmpty(), "picking a preset changes no binding")
    }
}
