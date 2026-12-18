package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

/** The pause menu's Display row switches fullscreen and agrees with the launcher's F11 / Alt+Enter keys. */
class FullscreenOptionTest {

    private val dir: File = kotlin.io.path.createTempDirectory("fullscreen").toFile()
    private val store = GameSettingsStore(gameSettingsFileIn(dir), LoggerService())

    /** Stands in for `WindowController.setFullscreen`. */
    private class FakeWindow(var fullscreen: Boolean) {
        val calls = mutableListOf<Boolean>()
        fun set(enabled: Boolean) {
            calls += enabled
            fullscreen = enabled
        }
    }

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun menu(window: FakeWindow, projectDefault: Boolean = true): PauseMenuSystem {
        val option = FullscreenOption.option(projectDefault, { window.fullscreen }, window::set)
        val options = GameOptions().also { it.register(option) }
        return PauseMenuSystem(setFrozen = {}, options = options, settings = { store }).also { it.init(playingLevel()) }
    }

    private fun displayRow(system: PauseMenuSystem): UIButtonComponent? =
        PauseMenu.find(system.menu!!, PauseMenu.OPTION_PREFIX + FullscreenOption.OPTION_ID)
            ?.getComponent<UIButtonComponent>()

    @Test
    fun pauseMenuClick_TogglesFullscreen_SavesIt_AndClicksBack() {
        val window = FakeWindow(fullscreen = true)
        val system = menu(window)
        assertEquals(emptyList<Boolean>(), window.calls, "scene load keeps the window as the launcher opened it")
        val row = displayRow(system)!!
        assertEquals("display.fullscreen", row.labelKey)

        row.onClick!!()
        assertFalse(window.fullscreen)
        assertEquals("display.windowed", row.labelKey)
        // The launcher reads the same value at the next start, and its keys toggle from it.
        val reloaded = GameSettingsStore(store.file, LoggerService()).settings
        assertEquals("false", reloaded.options[FullscreenOption.OPTION_ID])
        assertFalse(FullscreenOption.saved(reloaded, projectDefault = true))

        row.onClick!!()
        assertTrue(window.fullscreen)
        assertEquals(listOf(false, true), window.calls)
        assertEquals("display.fullscreen", row.labelKey)
    }

    @Test
    fun windowedProject_StartsOnWindowed() {
        val window = FakeWindow(fullscreen = false)
        val system = menu(window, projectDefault = false)
        assertEquals("display.windowed", displayRow(system)!!.labelKey)
        displayRow(system)!!.onClick!!()
        assertEquals(listOf(true), window.calls)
    }

    @Test
    fun keyToggleWhileOpen_RelabelsTheRow() {
        val window = FakeWindow(fullscreen = true)
        val system = menu(window)
        system.open()
        assertTrue(system.isOpen)
        // What the launcher's F11 / Alt+Enter do: switch the window and save the choice under the same id.
        window.set(false)
        store.update { it.copy(options = it.options + (FullscreenOption.OPTION_ID to "false")) }
        system.update(0f)
        assertEquals("display.windowed", displayRow(system)!!.labelKey)

        displayRow(system)!!.onClick!!()
        assertTrue(window.fullscreen, "the row toggles from the key's choice, not from a stale value")
    }

    @Test
    fun displayEntry_HidesTheRow_AndShowsItAgain() {
        assertTrue(PauseMenu.DISPLAY in PauseMenu.HIDEABLE_ENTRIES)
        store.update { it.copy(hiddenEntries = setOf(PauseMenu.DISPLAY)) }
        val window = FakeWindow(fullscreen = true)
        val system = menu(window)
        assertNull(displayRow(system))

        store.update { it.copy(hiddenEntries = emptySet()) }
        system.update(0f)
        assertNotNull(displayRow(system))
    }

    @Test
    fun hiddenOptionId_AlsoHidesTheRow() {
        store.update { it.copy(hiddenOptions = setOf(FullscreenOption.OPTION_ID)) }
        assertNull(displayRow(menu(FakeWindow(fullscreen = true))))
    }

    @Test
    fun saved_FallsBackToTheProject() {
        assertTrue(FullscreenOption.saved(GameSettings(), projectDefault = true))
        assertFalse(FullscreenOption.saved(GameSettings(), projectDefault = false))
        val bad = GameSettings(options = mapOf(FullscreenOption.OPTION_ID to "maybe"))
        assertTrue(FullscreenOption.saved(bad, projectDefault = true))
        val windowed = GameSettings(options = mapOf(FullscreenOption.OPTION_ID to "false"))
        assertFalse(FullscreenOption.saved(windowed, projectDefault = true))
    }

    @Test
    fun everyValue_HasALabelInEnglishAndFrench() {
        for (table in listOf("hud.properties", "hud_fr.properties")) {
            val props = Properties().apply {
                File("assets/Data/strings/game/$table").reader(Charsets.UTF_8).use { load(it) }
            }
            FullscreenOption.VALUES.forEach { v ->
                val key = FullscreenOption.labelKey(v)
                assertFalse(props.getProperty(key).isNullOrBlank(), "$table: $key")
            }
        }
    }
}
