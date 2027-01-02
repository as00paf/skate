package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SceneSource
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.launcher.GameSceneRestart
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.ui.SpawnLoadingSystem
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.Executor

/** The frames an exported game draws around a scene change; a script puts each scene's camera at [PLACED]. */
class SceneChangePictureTest {
    private val compiles = ArrayDeque<Runnable>()
    private var compilesAtOnce = true

    /** What each frame drew, as "scene camera-x"; null for a frame that left the last picture. */
    private val pictures = mutableListOf<String?>()
    private var playedFrames = 0

    private class CameraHost : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")

        override fun load(source: ScriptSource) = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = object : Script {
                override fun onCreate(ctx: ScriptContext) {
                    ctx.entity.transform.position.set(PLACED, 0f, 0f)
                }
            }
        })
    }

    private inner class Painter : System() {
        override val phase = SystemPhase.RENDER
        override val runsInEditMode get() = true

        override fun render(alpha: Float) {
            val x = engine.cameraManager.transform.worldMatrix.getTranslation(Vector3f()).x
            pictures[pictures.lastIndex] = "${scene.name} ${x.toInt()}"
        }
    }

    private inner class Simulation : System() {
        override fun update(dt: Float) {
            if (scene.isRunning) playedFrames++
        }
    }

    private val engine = Engine(referenceOnlyAssets = true).apply {
        logger.consoleSink = { _, _ -> }
        startHeadless()
        systemManager.getSystem<ScriptingSystem>()?.let(systemManager::removeSystem)
    }
    private val scripting = ScriptingSystem(
        engine.logger, engine.eventSystem,
        sceneManager = engine.sceneManager,
        compileExecutor = Executor { if (compilesAtOnce) it.run() else compiles.addLast(it) },
        readBytes = { "source".toByteArray() },
        hosts = ScriptHostRegistry().apply { register(CameraHost()) },
    ).also {
        it.sceneSource = object : SceneSource {
            override fun has(name: String) = true
            override fun load(name: String) = scene(name)
        }
    }

    init {
        engine.systemManager.addSystem(scripting)
        engine.systemManager.addSystem(Painter())
        engine.systemManager.addSystem(Simulation())
    }

    @AfterEach
    fun close() = engine.destroy()

    /** A scene called Plain has no script. */
    private fun scene(name: String) = Scene(name).apply {
        val camera = GameObject("Camera").addComponent(Transform()).addComponent(CameraComponent())
        if (name != "Plain") camera.addComponent(ScriptComponent("camera.fake"))
        addChild(camera)
    }

    private fun frames(count: Int): List<String?> {
        pictures.clear()
        repeat(count) {
            pictures += null
            engine.update(1f / 60f)
        }
        return pictures.toList()
    }

    private fun play(name: String) {
        engine.sceneManager.openScene(scene(name), forceSingle = true)
        engine.runtimePlaying = true
        frames(5)
    }

    private fun load(name: String) = assertTrue(scripting.requestScene(name) {})

    private fun compileAll() {
        while (compiles.isNotEmpty()) compiles.removeFirst().run()
    }

    @Test
    fun SceneLoad_KeepsTheOldPictureUntilTheScriptsPlacedTheCamera() {
        play("Title")
        compilesAtOnce = false
        load("Race")
        assertEquals(listOf(null, null, null, null), frames(4))

        compileAll()
        assertEquals(listOf("Race 7", "Race 7"), frames(2))
    }

    @Test
    fun SceneLoad_ThatTakesLong_DrawsItsLoadingScreen() {
        play("Title")
        compilesAtOnce = false
        load("Race")
        frames(2)
        val loading = engine.systemManager.getSystem<SpawnLoadingSystem>().orFail()
        Thread.sleep(LOADING_SCREEN_MILLIS)
        assertEquals(listOf("Race 0"), frames(1))
        assertTrue(loading.isOverlayVisible)

        compileAll()
        assertEquals(listOf("Race 7"), frames(1))
        assertEquals(false, loading.isOverlayVisible)
    }

    @Test
    fun Restart_KeepsTheOldPictureUntilTheScriptsPlacedTheCamera() {
        play("Race")
        val restart = GameSceneRestart(engine.sceneManager, engine.serializer, engine.eventSystem)
        engine.sceneManager.currentScene.orFail().children.first { it.name == "Camera" }
            .requireComponent<Transform>().translation.set(0f, 0f, 0f)
        restart.restart()
        assertEquals(listOf(null, "Race 7"), frames(2))
    }

    @Test
    fun SceneLoad_FromAPausedGame_DoesTheSameAndPlays() {
        play("Title")
        engine.setPaused(true)
        load("Race")
        assertEquals(listOf(null, null, "Race 7"), frames(3))
        assertEquals(false, engine.paused)
    }

    /** The frame of the change and the one that starts the scene are not played, with or without this hold. */
    @Test
    fun SceneWithoutScripts_IsDrawnInTheFirstFrameItPlays() {
        play("Title")
        load("Plain")
        playedFrames = 0
        assertEquals(listOf(null, null), frames(2))
        assertEquals(0, playedFrames)
        assertEquals(listOf("Plain 0"), frames(1))
        assertEquals(1, playedFrames)
    }

    private companion object {
        const val PLACED = 7f
        const val LOADING_SCREEN_MILLIS = 200L
    }
}
