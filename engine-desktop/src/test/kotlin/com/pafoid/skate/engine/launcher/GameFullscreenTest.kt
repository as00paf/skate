package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ui.GameSettings
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
import org.lwjgl.glfw.GLFW.GLFW_KEY_F11
import org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER
import org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT
import org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT
import java.io.File

class GameFullscreenTest {

    private val dir: File = kotlin.io.path.createTempDirectory("fullscreen").toFile()
    private val logger = LoggerService()
    private val store = GameSettingsStore(gameSettingsFileIn(dir), logger)
    private val applied = mutableListOf<Boolean>()

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun press(vararg began: Int, held: Set<Int> = emptySet()): (GameFullscreen) -> Boolean = { switch ->
        switch.update(pressed = { it in held || it in began }, began = { it in began })
    }

    /** A fresh store on the same file: what the next launch reads. */
    private fun savedAtNextLaunch(projectDefault: Boolean): Boolean =
        GameFullscreen.startFullscreen(GameSettingsStore(store.file, logger).settings, projectDefault)

    @Test
    fun `F11 toggles fullscreen and the next launch reads the choice back`() {
        val switch = GameFullscreen(store, initial = true, apply = { applied += it })

        assertTrue(press(GLFW_KEY_F11)(switch))
        assertFalse(switch.enabled)
        assertEquals(listOf(false), applied)
        assertFalse(savedAtNextLaunch(projectDefault = true))

        assertTrue(press(GLFW_KEY_F11)(switch))
        assertEquals(listOf(false, true), applied)
        assertTrue(savedAtNextLaunch(projectDefault = false))
    }

    @Test
    fun `Alt+Enter toggles fullscreen and the next launch reads the choice back`() {
        val switch = GameFullscreen(store, initial = false, apply = { applied += it })

        assertTrue(press(GLFW_KEY_ENTER, held = setOf(GLFW_KEY_LEFT_ALT))(switch))
        assertTrue(switch.enabled)
        assertTrue(savedAtNextLaunch(projectDefault = false))

        assertTrue(press(GLFW_KEY_KP_ENTER, held = setOf(GLFW_KEY_RIGHT_ALT))(switch))
        assertFalse(switch.enabled)
        assertEquals(listOf(true, false), applied)
        assertFalse(savedAtNextLaunch(projectDefault = true))
    }

    @Test
    fun `Enter without Alt, a held F11 and no key leave fullscreen alone`() {
        val switch = GameFullscreen(store, initial = true, apply = { applied += it })

        assertFalse(press(GLFW_KEY_ENTER)(switch))
        assertFalse(switch.update(pressed = { it == GLFW_KEY_F11 }, began = { false }))
        assertFalse(press()(switch))

        assertTrue(switch.enabled)
        assertTrue(applied.isEmpty())
        assertFalse(store.file.exists(), "nothing is saved until the player toggles")
    }

    @Test
    fun `an unset or unreadable choice starts with the project default`() {
        assertTrue(GameFullscreen.startFullscreen(GameSettings(), projectDefault = true))
        assertFalse(GameFullscreen.startFullscreen(GameSettings(), projectDefault = false))
        val garbled = GameSettings(options = mapOf(GameFullscreen.OPTION_ID to "yes"))
        assertTrue(GameFullscreen.startFullscreen(garbled, projectDefault = true))
    }

    @Test
    fun `set applies the value and saves it for the next launch`() {
        val switch = GameFullscreen(store, initial = true, apply = { applied += it })

        switch.set(false)

        assertFalse(switch.enabled)
        assertEquals(listOf(false), applied)
        assertFalse(savedAtNextLaunch(projectDefault = true))
    }

    @Test
    fun `toggling keeps the player's other options`() {
        store.update { it.copy(options = mapOf("engine.frameRate" to "60")) }
        GameFullscreen(store, initial = false, apply = {}).toggle()

        assertEquals(mapOf("engine.frameRate" to "60", GameFullscreen.OPTION_ID to "true"), store.settings.options)
    }
}
