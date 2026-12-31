package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.PackedScenes
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import io.mockk.mockk
import org.joml.Vector3f
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GameSceneRestartTest {

    private class Game(levelRestarts: Boolean) {
        val serializer = Serializer(AssetPaths())
        val events = EventSystem()
        val errors = ArrayList<ScriptErrorEvent>()
        val scenes = manager(events, serializer)
        private val afterFrame = ArrayDeque<() -> Unit>()
        private val packFiles = mapOf(
            "Assets/Scenes/Menu.scene" to encode(menu()),
            "Assets/Scenes/Level.scene" to encode(level(levelRestarts)),
        )
        private val pack = PackedScenes(packFiles.keys.toList()) { path ->
            packFiles[path]?.let { serializer.decodeFile<Scene>(FileKind.SCENE, it) }
        }
        lateinit var restart: GameSceneRestart
        private val scripting = ScriptingSystem(
            LoggerService(), events,
            services = ScriptServices(restart = { afterFrame.addLast { restart.restart() } }),
            sceneManager = scenes,
            compileExecutor = Executor(Runnable::run),
            readBytes = { SCRIPTS[it]?.toByteArray() },
            hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) },
        ).also { it.sceneSource = pack }

        init {
            events.subscribe<ScriptErrorEvent> { errors += it }
            events.subscribe<SceneAction.Changed> { start(it.scene) }
            val start = checkNotNull(pack.load("Menu")) { "the pack has no Menu scene" }
            scenes.openScene(start)
            start(start)
            restart = GameSceneRestart(scenes, serializer, events)
        }

        private fun start(scene: Scene) {
            scripting.init(scene)
            scene.isRunning = true
        }

        fun frame() {
            scripting.update(1f / 60f)
            while (afterFrame.isNotEmpty()) afterFrame.removeFirst()()
            assertEquals(emptyList(), errors.map { it.error })
        }

        fun current(): Scene = scenes.current()

        fun box(): Vector3f = current().children.first { it.name == "Box" }.transform().translation

        fun play() {
            current().children.first { it.name == "Box" }.transform().translation.set(9f, 9f, 9f)
            current().addChild(GameObject("Spawned"))
        }

        private fun encode(scene: Scene) = serializer.encodeFile(FileKind.SCENE, scene)
    }

    @Test
    fun ScriptRestart_AfterSwitchingScenes_RestoresTheSecondScene() {
        val game = Game(levelRestarts = true)
        game.frame()
        assertEquals("Level", game.current().name)
        game.play()

        game.frame()

        assertEquals(listOf("Level"), game.scenes.openScenes.map { it.name }, "Level restored, not Menu's launch state")
        assertEquals(Vector3f(1f, 2f, 3f), game.box())
        assertTrue(game.current().children.none { it.name == "Spawned" })
    }

    @Test
    fun PauseMenuRestart_AfterSwitchingScenes_RestoresTheSecondScene_EveryTime() {
        val game = Game(levelRestarts = false)
        game.frame()
        game.play()

        assertTrue(game.restart.restart())
        assertEquals(listOf("Level"), game.scenes.openScenes.map { it.name })
        assertEquals(Vector3f(1f, 2f, 3f), game.box())

        game.play()
        game.restart.restart()
        assertEquals(Vector3f(1f, 2f, 3f), game.box(), "a second restart goes back to the same point")
        assertEquals(1, game.current().children.count { it.name == "Box" })
        assertTrue(game.current().children.none { it.name == "Spawned" })
    }

    @Test
    fun Restart_WithoutSwitching_RestoresTheStartScene() {
        val events = EventSystem()
        assertEquals(false, GameSceneRestart(manager(events), Serializer(), events).restart(), "no scene open")

        val gameEvents = EventSystem()
        val scenes = manager(gameEvents)
        val start = Scene("Start").apply { addChild(GameObject("Box").addComponent(Transform(Vector3f(1f, 2f, 3f)))) }
        scenes.openScene(start)
        val gameRestart = GameSceneRestart(scenes, Serializer(), gameEvents)
        start.children[0].transform().translation.set(5f, 5f, 5f)

        assertTrue(gameRestart.restart())

        assertEquals("Start", scenes.current().name)
        assertEquals(Vector3f(1f, 2f, 3f), scenes.current().children[0].transform().translation)
    }

    @Test
    fun Restart_BackInASceneThatStayedOpen_RestoresItsFirstState() {
        val events = EventSystem()
        val scenes = manager(events)
        val hub = Scene("Hub").apply { addChild(GameObject("Box").addComponent(Transform(Vector3f(1f, 2f, 3f)))) }
        scenes.openScene(hub)
        val restart = GameSceneRestart(scenes, Serializer(), events)
        hub.children[0].transform().translation.set(9f, 9f, 9f)
        scenes.openScene(level(restarts = false))
        scenes.switchScene(hub)

        assertTrue(restart.restart())

        assertEquals("Hub", scenes.current().name)
        assertEquals(Vector3f(1f, 2f, 3f), scenes.current().children[0].transform().translation)
        assertEquals(listOf("Hub", "Level"), scenes.openScenes.map { it.name })
    }

    @Test
    fun Close_UnsubscribesAndDropsTheSnapshots_ASceneOpenedAfterIsNotRemembered() {
        val events = EventSystem()
        val scenes = manager(events)
        val start = Scene("Start").apply { addChild(GameObject("Box").addComponent(Transform(Vector3f(1f, 2f, 3f)))) }
        scenes.openScene(start)
        val restart = GameSceneRestart(scenes, Serializer(), events)
        val box = { scenes.current().children[0].transform().translation }
        box().set(5f, 5f, 5f)

        restart.close()

        val other = Scene("Other").apply { addChild(GameObject("Box").addComponent(Transform(Vector3f(7f, 7f, 7f)))) }
        scenes.openScene(other)
        assertEquals("Other", scenes.current().name)
        box().set(8f, 8f, 8f)
        assertTrue(restart.restart(), "a closed restart still restores, from a fresh capture")
        assertEquals(Vector3f(8f, 8f, 8f), box())
    }

    private companion object {
        const val MENU_SCRIPT = "Assets/Scripts/Menu.lua"
        const val LEVEL_SCRIPT = "Assets/Scripts/Level.lua"
        val SCRIPTS = mapOf(
            MENU_SCRIPT to "function onCreate(ctx) ctx.scene.load('Level') end",
            LEVEL_SCRIPT to "function onCreate(ctx) ctx.scene.restart() end",
        )

        fun SceneManager.current(): Scene = checkNotNull(currentScene) { "no scene is open" }

        fun GameObject.transform(): Transform = checkNotNull(getComponent<Transform>()) { "$name has no Transform" }

        fun manager(events: EventSystem, serializer: Serializer = Serializer()) =
            SceneManager(mockk(relaxed = true), events, serializer, mockk(relaxed = true), mockk(relaxed = true))

        fun menu() = Scene("Menu").apply {
            addChild(GameObject("Director").addComponent(Transform()).addComponent(ScriptComponent(MENU_SCRIPT)))
        }

        fun level(restarts: Boolean) = Scene("Level").apply {
            addChild(GameObject("Box").addComponent(Transform(Vector3f(1f, 2f, 3f))))
            if (restarts) addChild(GameObject("Director").addComponent(ScriptComponent(LEVEL_SCRIPT)))
        }
    }
}
