package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.runtime.GameScriptGame
import com.pafoid.skate.engine.scripting.runtime.ScriptGameControls
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayerSettingsTest {
    @TempDir
    lateinit var dir: File

    private val warnings = ArrayList<String>()

    private fun store() = GameSettingsStore(gameSettingsFileIn(dir), LoggerService())

    private fun scriptGame(settings: PlayerSettings) = GameScriptGame(ScriptGameControls(settings), warnings::add)

    @Test
    fun WithoutAudioOrWindow_AScriptsChoicesAreKept_AndTheNextRunReadsThem() {
        val store = store()
        val game = scriptGame(PlayerSettings(store = { store }))
        assertEquals(1f, game.masterVolume)
        assertEquals(FrameRateOption.PROJECT, game.frameRate)
        assertFalse(game.fullscreen)

        game.masterVolume = 0.4f
        game.frameRate = "144"
        game.fullscreen = true

        val reopened = store()
        listOf(game, scriptGame(PlayerSettings(store = { reopened }))).forEach {
            assertEquals(0.4f, it.masterVolume)
            assertEquals("144", it.frameRate)
            assertTrue(it.fullscreen)
        }
    }

    /** Switching to a project whose player chose nothing must not keep the last one's volumes. */
    @Test
    fun BusVolumes_AreTheStoresOwn_WhenAnotherOneIsAttached() {
        var store: GameSettingsStore? = null
        val heard = HashMap<BusId, Float>()
        val settings = PlayerSettings(store = { store }, applyBusVolume = heard::set)
        settings.setBusVolume(BusId.SFX, 0.2f)
        assertEquals(0.2f, settings.busVolume(BusId.SFX), "without a store, for the session")

        store = store()
        settings.applySavedVolumes()

        assertEquals(1f, settings.busVolume(BusId.SFX))
        assertEquals(mapOf(BusId.MUSIC to 1f, BusId.SFX to 1f, BusId.UI to 1f), heard)
    }

    @Test
    fun WithoutAStore_ChoicesLastForTheSession() {
        val game = scriptGame(PlayerSettings())

        game.masterVolume = 0.4f
        game.frameRate = "60"
        game.fullscreen = true

        assertEquals(0.4f, game.masterVolume)
        assertEquals("60", game.frameRate)
        assertTrue(game.fullscreen)
    }

    @Test
    fun AScriptsChoice_IsAppliedAtOnce_AndShownByThePauseMenu_AndTheOtherWayRound() {
        val store = store()
        val limiter = FrameLimiter()
        var window = true
        var heard = 1f
        val frameRate = FrameRateOption.option(limiter, projectFps = 90)
        val options = GameOptions().apply {
            register(frameRate)
            register(FullscreenOption.option(projectDefault = true, { window }, { window = it }))
        }
        val settings = PlayerSettings(options, { store }, { heard }, { heard = it })
        val menu = PauseMenuSystem(setFrozen = {}, options = options, settings = { store })
        menu.player = settings
        menu.init(playingLevel())
        val game = scriptGame(settings)
        assertTrue(game.fullscreen, "the project's display mode until the player chooses")

        game.masterVolume = 0.25f
        game.frameRate = "30"
        game.fullscreen = false

        assertEquals(0.25f, heard)
        assertEquals(30, limiter.targetFps)
        assertFalse(window)
        menu.open()
        assertEquals("frameRate.30", label(menu, FrameRateOption.OPTION_ID))
        assertEquals("display.windowed", label(menu, FullscreenOption.OPTION_ID))
        assertEquals(0.25f, slider(menu).value)

        menu.cycle(frameRate)
        slider(menu).setValueFromUser(0.75f)

        assertEquals("60", game.frameRate)
        assertEquals(0.75f, game.masterVolume)
        assertEquals(0.75f, store().settings.masterVolume)
    }

    @Test
    fun BadValues_AreIgnoredWithAWarning_AndNothingIsWritten() {
        val store = store()
        val game = scriptGame(PlayerSettings(store = { store }))

        game.frameRate = "75"
        game.masterVolume = Float.NaN

        assertEquals(FrameRateOption.PROJECT, game.frameRate)
        assertEquals(1f, game.masterVolume)
        assertEquals(2, warnings.size, "$warnings")
        assertTrue("project, 30, 60, 120, 144, uncapped" in warnings.first(), warnings.first())
        assertFalse(store.file.exists())
    }

    @Test
    fun SettingTheSameValueAgain_DoesNotWriteTheFile() {
        val store = store()
        val game = scriptGame(PlayerSettings(store = { store }))
        game.masterVolume = 0.5f
        game.frameRate = "60"
        assertTrue(store.file.delete())

        game.masterVolume = 0.5f
        game.frameRate = "60"

        assertFalse(store.file.exists())
    }

    private fun label(menu: PauseMenuSystem, option: String): String? =
        row(menu, PauseMenu.OPTION_PREFIX + option)?.getComponent<UIButtonComponent>()?.labelKey

    private fun slider(menu: PauseMenuSystem) =
        requireNotNull(row(menu, PauseMenu.VOLUME)?.getComponent<UISliderComponent>())

    private fun row(menu: PauseMenuSystem, name: String) = menu.menu?.let { PauseMenu.find(it, name) }
}
