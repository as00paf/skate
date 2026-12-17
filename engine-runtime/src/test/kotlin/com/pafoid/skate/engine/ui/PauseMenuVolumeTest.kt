package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.getComponent
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.File

/** The pause menu's master volume is kept in game.settings.json between runs, like the language. */
class PauseMenuVolumeTest {

    private val dir: File = kotlin.io.path.createTempDirectory("volume").toFile()
    private val logger = LoggerService()

    @AfterEach
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    /** One run of the game: its own AudioSystem, settings loaded from disk, the menu wired as Engine wires it. */
    private inner class Run(attachAtInit: Boolean = true) {
        val audio = AudioSystem(
            AudioEngine(logger, FakeAudioBackend().backend), logger,
            mockk<AssetsManager>(relaxed = true), mockk<CameraManager>(relaxed = true),
        )
        var store: GameSettingsStore? = if (attachAtInit) GameSettingsStore(gameSettingsFileIn(dir), logger) else null
        val menu = PauseMenuSystem(
            setFrozen = {},
            volume = { audio.masterVolume },
            setVolume = { audio.masterVolume = it },
            settings = { store },
        )
        val scene = Scene("Level").also { it.isRunning = true }
        val slider get() = PauseMenu.find(menu.menu, PauseMenu.VOLUME)!!.getComponent<UISliderComponent>()!!

        init {
            menu.init(scene)
        }

        /** The exported game attaches the store after the scene loaded (GameLocale.onStoreChanged). */
        fun attach() {
            store = GameSettingsStore(gameSettingsFileIn(dir), logger)
            menu.settingsChanged()
        }
    }

    @Test
    fun sliderVolume_IsRestoredOnTheNextRun_AndShownByTheSlider() {
        val first = Run()
        first.menu.open()
        first.slider.setValueFromUser(0.3f)
        assertEquals(0.3f, first.audio.masterVolume, 1e-6f)

        val second = Run()

        assertEquals(0.3f, second.store!!.settings.masterVolume!!, 1e-6f)
        assertEquals(0.3f, second.audio.masterVolume, 1e-6f)
        second.menu.open()
        assertEquals(0.3f, second.slider.value, 1e-6f)
    }

    @Test
    fun storeAttachedAfterSceneLoad_StillRestoresTheVolume() {
        Run().also { it.menu.open(); it.slider.setValueFromUser(0.6f) }

        val second = Run(attachAtInit = false)
        assertEquals(1f, second.audio.masterVolume, 1e-6f, "nothing saved is known before the store is attached")
        second.attach()

        assertEquals(0.6f, second.audio.masterVolume, 1e-6f)
    }

    @Test
    fun untouchedVolume_IsNotWritten_AndKeepsTheGameLevel() {
        val run = Run()
        run.audio.masterVolume = 0.8f
        run.menu.open()
        run.menu.init(Scene("Restarted").also { it.isRunning = true })

        assertNull(GameSettingsStore(gameSettingsFileIn(dir), logger).settings.masterVolume)
        assertEquals(0.8f, run.audio.masterVolume, 1e-6f)
    }
}
