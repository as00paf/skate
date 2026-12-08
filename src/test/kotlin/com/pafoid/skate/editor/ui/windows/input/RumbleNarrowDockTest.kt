package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.RumbleManager
import imgui.ImGui
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/**
 * EDT-123 (review of INP-13/INP-17): Key Bindings › Test › Rumble at a narrow dock, with the real EN and FR strings:
 * labels sit in the row's label column (or above), messages wrap, and nothing runs past the dock's right edge.
 */
class RumbleNarrowDockTest {
    private val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
    private val mappings = InputMappings()
    private var hasProject = true
    private lateinit var panel: InputTestPanel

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
        val rumble = RumbleManager()
        panel = InputTestPanel(
            strings, EventSystem(), mockk<InputProvider>(relaxed = true), { null }, { null }, { rumble },
            { mappings.rumbleProfiles.takeIf { hasProject } },
        )
    }

    @AfterEach
    fun teardown() {
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ImGui.destroyContext()
    }

    /** Draws the section in a [width]-pixel window for a few frames; returns how far the content overflows sideways. */
    private fun overflow(width: Float): Float {
        var scroll = 0f
        repeat(3) {
            ImGui.newFrame()
            ImGui.setNextWindowPos(20f, 20f)
            ImGui.setNextWindowSize(width, 900f)
            ImGui.begin("Key Bindings")
            panel.renderRumble(emptyList())
            scroll = ImGui.getScrollMaxX()
            ImGui.end()
            ImGui.render()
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
