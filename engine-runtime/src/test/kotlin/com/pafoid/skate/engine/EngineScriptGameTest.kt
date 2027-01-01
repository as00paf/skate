package com.pafoid.skate.engine

import com.pafoid.skate.engine.audio.AudioConfig
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ConflictResolution
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.net.InMemoryNetwork
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.net.session.NetSessionSystem
import com.pafoid.skate.engine.net.session.NetTransports
import com.pafoid.skate.engine.net.session.NetWorld
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.scripting.runtime.GameScriptGame
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptInput
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptPhysics
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseRequested
import com.pafoid.skate.engine.ui.PauseSource
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The engine side of `ctx.game` and `ctx.saves.data`: the same volume, language, quit and saves as the pause menu. */
class EngineScriptGameTest {
    @TempDir
    lateinit var dir: File

    private val engine = Engine()
    private val services = engine.scriptServices(NoOpScriptInput, NoOpScriptPhysics)
    private val scriptGame = GameScriptGame(services.game) {}

    @Test
    fun Volume_IsTheAudioSystemsMasterVolume() {
        val audio = engine.createAudioSystem(mockk<PhysicsSystem>(relaxed = true))
        engine.systemManager.addSystem(audio)

        scriptGame.masterVolume = 0.3f

        assertEquals(0.3f, audio.masterVolume)
        assertEquals(0.3f, scriptGame.masterVolume)
    }

    /** As the exported game starts: the project's mix, the player's settings, then the first scene. */
    @Test
    fun BusVolumes_ReachTheMixer_AndTheNextRunHasThem_OverTheProjectsMix() {
        val file = File(dir, "game.settings.json")
        fun start(): Pair<Engine, GameScriptGame> {
            val run = Engine()
            run.systemManager.addSystem(run.createAudioSystem(mockk<PhysicsSystem>(relaxed = true)))
            run.systemManager.addSystem(run.createPauseMenu())
            run.audioEngine.applyConfig(AudioConfig(musicVolume = 0.8f))
            run.gameLocale.attach(GameSettingsStore(file, run.logger))
            run.sceneManager.openScene(Scene("Title"))
            return run to GameScriptGame(run.scriptServices(NoOpScriptInput, NoOpScriptPhysics).game) {}
        }
        val (_, game) = start()
        assertEquals(1f, game.musicVolume)
        game.masterVolume = 0.5f
        game.musicVolume = 0.5f
        game.effectsVolume = 0.25f

        val (next, nextGame) = start()

        assertEquals(0.5f, nextGame.musicVolume)
        assertEquals(0.25f, nextGame.effectsVolume)
        assertEquals(0.5f * 0.5f * 0.8f, next.audioEngine.mixer.sourceGain(BusId.MUSIC, 1f), 1e-5f)
        assertEquals(0.5f * 0.25f, next.audioEngine.mixer.sourceGain(BusId.SFX, 1f), 1e-5f)
    }

    @Test
    fun PlayerSettings_AreThePauseMenus_AndAreKeptForTheNextRun_WithoutAudio() {
        val file = File(dir, "game.settings.json")
        engine.gameLocale.attach(GameSettingsStore(file, engine.logger))
        assertSame(engine.playerSettings, services.game.player)
        assertSame(engine.playerSettings, engine.createPauseMenu().player)

        scriptGame.masterVolume = 0.3f
        scriptGame.frameRate = "120"
        scriptGame.fullscreen = true

        assertEquals(0.3f, scriptGame.masterVolume)
        val nextEngine = Engine()
        nextEngine.gameLocale.attach(GameSettingsStore(file, nextEngine.logger))
        val nextRun = GameScriptGame(nextEngine.scriptServices(NoOpScriptInput, NoOpScriptPhysics).game) {}
        assertEquals(0.3f, nextRun.masterVolume)
        assertEquals("120", nextRun.frameRate)
        assertTrue(nextRun.fullscreen)
    }

    @Test
    fun Language_SwitchesTheGameText_AndIsKeptForTheNextRun() {
        val file = File(dir, "game.settings.json")
        engine.gameLocale.attach(GameSettingsStore(file, engine.logger))

        services.game.setLanguage.orFail()("fr")

        assertEquals("fr", services.game.language())
        assertEquals("fr", engine.gameStrings.locale)
        val nextRun = GameSettingsStore(file, engine.logger).settings
        assertEquals("fr", nextRun.locale)
        assertTrue(nextRun.localeChosen)
    }

    @Test
    fun Controls_AreKeptInThePlayersSettings_AndBackOnlyCancelsAWait() {
        val file = File(dir, "game.settings.json")
        val input = engine.createInputSystem()
        engine.systemManager.addSystem(input)
        engine.gameLocale.attach(GameSettingsStore(file, engine.logger))
        val wired = engine.scriptServices(NoOpScriptInput, NoOpScriptPhysics, inputSystem = input)
        val controls = checkNotNull(wired.controls)

        controls.player.rebind("ui.confirm", ActionBinding.Key(Keys.E), null, ConflictResolution.REJECT)
        val nextRun = GameSettingsStore(file, engine.logger).settings
        assertEquals(ActionBinding.Key(Keys.E), nextRun.bindings.getValue("ui.confirm").first())

        var pauses = 0
        engine.eventSystem.subscribe<PauseRequested> { pauses++ }
        engine.runtimePlaying = true
        controls.listener.listen {}
        engine.requestPause(PauseSource.BACK)
        assertFalse(controls.listener.isListening)
        assertEquals(0, pauses)
        engine.requestPause(PauseSource.BACK)
        assertEquals(1, pauses)
    }

    @Test
    fun Quit_IsThePauseMenusQuit_AfterTheFrame() {
        var quits = 0
        engine.pauseActions.quit = { quits++ }

        services.game.quit.orFail()()

        assertEquals(0, quits, "never in the middle of the frame's systems")
    }

    /** `ctx.game.paused` is the pause menu's freeze: only in Play, and stopping Play clears it. */
    @Test
    fun Paused_IsThePauseMenusFreeze_OnlyInPlay() {
        val pause = services.game.pause.orFail()

        pause.setPaused(true)
        assertFalse(pause.paused(), "outside Play a pause is ignored")

        engine.runtimePlaying = true
        pause.setPaused(true)
        assertTrue(engine.paused)
        assertTrue(pause.paused())
        pause.setPaused(false)
        assertFalse(engine.systemManager.paused)
    }

    /** Opening a menu on one peer never stops the match for the others. */
    @Test
    fun Paused_NeverStopsAnOnlineGame_AndFreezesAgainOnceItEnded() {
        val net = InMemoryNetwork()
        val session = NetSession(
            NoOpPlatformServices("host"),
            NetWorld(loadScene = { _, _ -> false }),
            config = { NetConfig() },
            transports = NetTransports(direct = { net.createTransport() }),
        )
        engine.netSession = { session }
        engine.systemManager.addSystem(NetSessionSystem(session) { net.nowMs })
        engine.sceneManager.openScene(Scene("Arena"))
        engine.runtimePlaying = true
        fun clockAfter(frames: Int): Double {
            repeat(frames) { engine.stepSimulation(engine.systemManager.fixedTimeStep) }
            return session.time
        }
        val pause = services.game.pause.orFail()

        pause.setPaused(true)
        val offline = session.time
        assertEquals(offline, clockAfter(10), "single player freezes")

        assertTrue(session.host())
        val hosted = clockAfter(1)
        assertFalse(engine.paused, "hosting from a paused game resumes it")
        pause.setPaused(true)
        assertTrue(clockAfter(30) > hosted + 0.4, "the match clock runs while the host's menu is open")
        assertFalse(pause.paused())

        session.leave()
        pause.setPaused(true)
        val left = session.time
        assertEquals(left, clockAfter(10))
        assertTrue(pause.paused())
    }

    @Test
    fun SaveData_IsInEverySlot_AndStartingPlayEmptiesIt() {
        assertSame(engine.scriptSaveData, services.saveData)
        val saves = engine.openGameSaves("Menu Game", File(dir, "Saves"))
        services.saveData.values["coins"] = 7
        saves.save("slot1", Scene("Level1"))
        services.saveData.values["coins"] = 0

        assertTrue(saves.load("slot1", Scene("Level1")))
        assertEquals(7, services.saveData.values["coins"])

        engine.runtimePlaying = true
        assertEquals(emptyMap(), services.saveData.values, "a new Play run starts with no data")
        services.saveData.values["coins"] = 1
        engine.runtimePlaying = true
        assertEquals(1, services.saveData.values["coins"], "only a start clears it")
    }
}
