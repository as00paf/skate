package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.RumbleManager
import imgui.ImGui
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class RumbleNarrowDockTest {
    private val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
    private val mappings = InputMappings()
    private var hasProject = true
    private lateinit var panel: InputTestPanel

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    @BeforeEach
    fun setup() {
        val rumble = RumbleManager()
        panel = InputTestPanel(
            strings, EventSystem(), mockk<InputProvider>(relaxed = true), { null }, { null }, { rumble },
            { mappings.rumbleProfiles.takeIf { hasProject } },
        )
    }

    private fun overflow(width: Float): Float {
        var scroll = 0f
        repeat(3) {
            ImGuiTestHarness.windowFrame("Key Bindings", 20f, 20f, width = width, height = 900f) {
                panel.renderRumble(emptyList())
                scroll = ImGui.getScrollMaxX()
            }
        }
        return scroll
    }

    @Test
    fun RumbleSection_FitsANarrowDock_InEnglishAndFrench() {
        panel.profileEditor.name = "not a valid id!"
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            for (project in listOf(true, false)) {
                hasProject = project
                assertEquals(0f, overflow(240f), "$locale, project=$project: nothing past the right edge")
            }
        }
    }
}
