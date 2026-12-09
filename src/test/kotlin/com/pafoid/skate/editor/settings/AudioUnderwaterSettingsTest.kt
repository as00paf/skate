package com.pafoid.skate.editor.settings

import com.pafoid.skate.editor.commands.objects.EditAudioBusesCommand
import com.pafoid.skate.editor.events.AudioAction
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.engine.project.GameplaySettings
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.ui.windows.audio.AudioMixerPanel
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.audio.AudioConfig
import com.pafoid.skate.engine.audio.Mixer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.io.File
import com.pafoid.skate.engine.settings.AudioSettings

/**
 * EDT-164 (AUD-22): the underwater filter's settings in the project's audio settings: edited, clamped, saved, passed by
 * toConfig() to the mixer, undoable as a bus edit, and drawn in the Audio Mixer panel with EN/FR labels.
 */
class AudioUnderwaterSettingsTest {
    private val edited = AudioSettings(underwaterEnabled = false, underwaterLowPass = 0.3f, underwaterFade = 1.5f, underwaterReverbSend = 0.6f)

    @Test
    fun defaults_AreTheEnginesDefaults() {
        val config = AudioSettings().toConfig()
        val engine = AudioConfig()
        assertEquals(engine.underwaterEnabled, config.underwaterEnabled)
        assertEquals(engine.underwaterLowPass, config.underwaterLowPass)
        assertEquals(engine.underwaterFade, config.underwaterFade)
        assertEquals(engine.underwaterReverbSend, config.underwaterReverbSend)
    }

    @Test
    fun editedFields_AreCarriedByToConfig_AndReachTheMixer() {
        val config = edited.toConfig()
        assertEquals(false, config.underwaterEnabled)
        assertEquals(0.3f, config.underwaterLowPass)
        assertEquals(1.5f, config.underwaterFade)
        assertEquals(0.6f, config.underwaterReverbSend)

        val mixer = Mixer().apply { applyConfig(config) }
        assertFalse(mixer.underwaterEnabled)
        assertEquals(0.3f, mixer.underwaterLowPass)
        assertEquals(1.5f, mixer.underwaterFade)
        assertEquals(0.6f, mixer.underwaterReverbSend)
    }

    @Test
    fun outOfRangeValues_AreClamped() {
        val wild = AudioSettings(underwaterLowPass = 3f, underwaterFade = 99f, underwaterReverbSend = -1f).toConfig()
        assertEquals(1f, wild.underwaterLowPass)
        assertEquals(AudioSettings.MAX_UNDERWATER_FADE, wild.underwaterFade)
        assertEquals(0f, wild.underwaterReverbSend)
        val nan = AudioSettings(underwaterLowPass = Float.NaN, underwaterFade = Float.NaN, underwaterReverbSend = Float.NaN).toConfig()
        assertEquals(1f, nan.underwaterLowPass, "NaN: no muffling")
        assertEquals(0f, nan.underwaterFade)
        assertEquals(0f, nan.underwaterReverbSend)
    }

    @Test
    fun theFields_AreSavedWithTheProject_AndOlderFilesReadTheDefaults() {
        val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val text = json.encodeToString(GameplaySettings.serializer(), GameplaySettings(audio = edited))
        assertEquals(edited, json.decodeFromString(GameplaySettings.serializer(), text).audio)

        val older = text.replace(Regex(""","underwater\w+":[^,}]+"""), "")
        assertFalse(older.contains("underwater"), older)
        assertEquals(AudioSettings(), json.decodeFromString(GameplaySettings.serializer(), older).audio)
    }

    @Test
    fun anEdit_IsUndoableAsABusEdit() {
        var stored = AudioSettings()
        val command = EditAudioBusesCommand({ stored }, { stored = it }, edited)
        assertFalse(command.isNoOp)
        command.execute()
        assertEquals(edited, stored)
        command.undo()
        assertEquals(AudioSettings(), stored)
    }

    @Test
    fun theMixerPanel_DrawsTheUnderwaterRows_InEnglishAndFrench() {
        val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        val keys = listOf(
            "lbl.audio.underwater", "lbl.audio.underwater.enabled", "tooltip.audio.underwater.enabled", "tooltip.audio.underwater.low_pass",
            "lbl.audio.underwater.fade", "lbl.audio.underwater.fade.format", "tooltip.audio.underwater.fade", "tooltip.audio.underwater.reverb_send",
        )
        val events = mockk<EventSystem>(relaxed = true)
        val projects = mockk<ProjectManager> { every { currentProject?.gameplaySettings?.audio } returns edited }
        val panel = AudioMixerPanel(strings, events, projects)
        ImGui.createContext()
        try {
            val io = ImGui.getIO()
            io.iniFilename = null
            io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
            io.setDisplaySize(1200f, 1200f)
            io.deltaTime = 1f / 60f
            ImGuiStyleManager.invalidate()
            ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
            ImGuiStyleManager.sync("dark")
            for (locale in listOf("en", "fr")) {
                strings.setLocale(locale)
                keys.forEach { assertFalse(strings.getString(it).startsWith("!!"), "$locale $it") }
                ImGui.newFrame()
                ImGui.begin("Audio Mixer")
                panel.render()
                ImGui.end()
                ImGui.render()
            }
        } finally {
            ImGuiStyleManager.library = ThemeLibrary(emptyList())
            ImGui.destroyContext()
        }
        verify(exactly = 0) { events.publish(any<AudioAction>()) }
    }
}
