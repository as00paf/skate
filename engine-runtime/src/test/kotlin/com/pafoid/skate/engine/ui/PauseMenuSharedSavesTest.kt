package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.SaveSections
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptInput
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptPhysics
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * The pause menu's Save and Load use the engine's shared `gameSaves`, the one scripts reach through `ctx.saves`: a
 * quick save a script writes is the one the menu loads, and the other way round.
 */
class PauseMenuSharedSavesTest {

    @TempDir
    lateinit var dir: File

    /** The game's own state, saved as a game section. */
    private class Score : SaveParticipant {
        var points = 0
        override fun write(save: SaveGame) = save.put(SaveSections.game("score"), byteArrayOf(points.toByte()))
        override fun read(save: SaveGame) { save[SaveSections.game("score")]?.let { points = it[0].toInt() } }
    }

    private val engine = Engine().also { it.runtimePlaying = true }
    private val pause = engine.createPauseMenu(defer = { it() })
    private var frame = UiInputFrame()
    private val scene = playingLevel()
    private val score = Score()

    init {
        val input = UiInputSystem { frame }.also { it.onPause = pause::open }
        listOf(pause, UiLayoutSystem(screen = { UiScreenSize(1920, 1080) }), input).forEach { engine.systemManager.addSystem(it) }
        engine.systemManager.start()
        engine.systemManager.loadScene(scene)
        scene.isRunning = true
        step()
    }

    @AfterEach
    fun cleanup() = engine.destroy()

    private fun step(f: UiInputFrame = UiInputFrame()) {
        frame = f
        engine.systemManager.update(1f / 60f)
    }

    private fun esc() = step(UiInputFrame(cancel = true, pause = true))

    private fun click(name: String) {
        val r = PauseMenu.find(pause.menu.orFail(), name).orFail().requireComponent<UIElementComponent>().rect
        val s = pause.menu.orFail().requireComponent<UICanvasComponent>().scale
        val x = (r.x + r.w / 2f) * s
        val y = (r.y + r.h / 2f) * s
        step(UiInputFrame(x, y))
        step(UiInputFrame(x, y, pointerDown = true, pointerPressed = true))
        step(UiInputFrame(x, y, pointerReleased = true))
    }

    private fun interactable(name: String) =
        PauseMenu.find(pause.menu.orFail(), name).orFail().requireComponent<UIElementComponent>().interactable

    /** A script run with the engine's script services (as ScriptingSystem gets them), calling [body] each update. */
    private fun script(body: (ScriptContext) -> Unit): () -> Unit {
        val script = object : Script {
            override fun onUpdate(ctx: ScriptContext, dt: Float) = body(ctx)
        }
        val host = object : ScriptHost {
            override val language = ScriptLanguage.LUA
            override val fileExtensions = setOf("fake")
            override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
                override fun instantiate() = script
            })
        }
        val component = ScriptComponent("saver.fake")
        scene.addChild(GameObject("Saver").addComponent(Transform()).addComponent(component))
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            services = engine.scriptServices(NoOpScriptInput, NoOpScriptPhysics),
            sceneRoot = { scene },
            onError = { throw AssertionError(it.toString()) },
            readSource = { "" },
        )
        return { runtime.update(listOf(component), 0.1f) }
    }

    @Test
    fun aScriptSaves_ThePauseMenuLoadsIt() {
        engine.openGameSaves("Showcase", dir).register(score)
        val saved = mutableListOf<Boolean>()
        val tick = script { ctx -> if (saved.isEmpty()) saved += ctx.saves.save(PauseMenu.SAVE_SLOT) }

        score.points = 7
        tick()
        assertEquals(listOf(true), saved)
        assertTrue(File(dir, "${PauseMenu.SAVE_SLOT}.sksave").isFile, "the script wrote the shared quick save")

        score.points = 42
        esc()
        click(PauseMenu.LOAD)
        assertEquals(7, score.points, "the menu loaded the script's save")
        assertFalse(pause.isOpen)
    }

    @Test
    fun thePauseMenuSaves_AScriptLoadsIt() {
        engine.openGameSaves("Showcase", dir).register(score)
        val loaded = mutableListOf<Boolean>()
        val tick = script { ctx -> loaded += ctx.saves.load(PauseMenu.SAVE_SLOT) }

        score.points = 5
        esc()
        click(PauseMenu.SAVE)
        score.points = 0
        tick()
        assertEquals(listOf(true), loaded)
        assertEquals(5, score.points)
    }

    @Test
    fun theMenuFollowsTheOpenProject() {
        esc()
        assertFalse(interactable(PauseMenu.SAVE), "no project open: nowhere to save")
        assertFalse(interactable(PauseMenu.LOAD))
        esc()

        engine.openGameSaves("Showcase", dir)
        esc()
        assertTrue(interactable(PauseMenu.SAVE))
        click(PauseMenu.SAVE)
        assertTrue(File(dir, "${PauseMenu.SAVE_SLOT}.sksave").isFile)
        esc()

        engine.closeGameSaves()
        esc()
        assertFalse(interactable(PauseMenu.LOAD))
        assertFalse(pause.load())
    }
}
