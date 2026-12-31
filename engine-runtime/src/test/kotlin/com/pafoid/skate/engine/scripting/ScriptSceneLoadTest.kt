package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SceneSource
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.project.PackedScenes
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import io.mockk.mockk
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** `ctx.scene.load` opens a scene that is not open from the scene source (the exported game's pack). */
class ScriptSceneLoadTest {

    /** The exported game: only the Menu is open; its script loads [target] once. */
    private class Game(target: String, source: SceneSource?) {
        val logger = LoggerService()
        val events = EventSystem()
        val errors = ArrayList<ScriptErrorEvent>()
        val menu = Scene("Menu")
        val sceneEvents = EventSystem()
        val scenes = SceneManager(
            mockk(relaxed = true), sceneEvents, Serializer(AssetPaths()),
            mockk(relaxed = true), mockk(relaxed = true),
        )
        val scripting = ScriptingSystem(
            logger, events,
            sceneManager = scenes,
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == PATH) script(target).toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) },
        ).also { it.sceneSource = source }

        init {
            events.subscribe<ScriptErrorEvent> { errors += it }
            menu.addChild(GameObject("Director").addComponent(Transform()).addComponent(ScriptComponent(PATH)))
            scenes.openScene(menu)
            scripting.init(menu)
            menu.isRunning = true
        }

        fun frame() = scripting.update(1f / 60f)

        fun said(): List<String> {
            assertEquals(emptyList(), errors.map { it.error })
            return logger.logs.map { it.message.substringAfter("] ") }.filter { it.startsWith("load ") }
                .ifEmpty { listOf("logs: " + logger.logs.joinToString(" | ") { it.message }) }
        }
    }

    private class FakePack(vararg names: String) : SceneSource {
        val scenes = names.associateWith { Scene(it) }
        val loads = ArrayList<String>()

        override fun has(name: String) = name in scenes

        override fun load(name: String): Scene? = scenes[name].also { loads += name }
    }

    @Test
    fun Load_SceneOnlyInThePack_OpensItInPlaceOfTheMenu() {
        val pack = FakePack("Level")
        val game = Game("Level", pack)

        game.frame()

        assertEquals(listOf("load true"), game.said())
        assertEquals(listOf("Level"), pack.loads)
        assertSame(pack.scenes["Level"], game.scenes.currentScene)
        assertEquals(listOf("Level"), game.scenes.openScenes.map { it.name }, "the menu is closed")
    }

    @Test
    fun Load_UnknownScene_ReturnsFalse_AndKeepsTheMenu() {
        val pack = FakePack("Level")
        val game = Game("Nowhere", pack)

        game.frame()

        assertEquals(listOf("load false"), game.said())
        assertEquals(emptyList(), pack.loads)
        assertSame(game.menu, game.scenes.currentScene)
    }

    @Test
    fun Load_OpenScene_SwitchesWithoutReadingThePack() {
        val pack = FakePack("Menu")
        val game = Game("Menu", pack)

        game.frame()

        assertEquals(listOf("load true"), game.said())
        assertEquals(emptyList(), pack.loads)
        assertSame(game.menu, game.scenes.currentScene)
    }

    @Test
    fun LoadFresh_OpenScene_ReadsItAgainFromThePack() {
        val pack = FakePack("Menu")
        val game = Game("Menu', true, '", pack)

        game.frame()

        assertEquals(listOf("load true"), game.said())
        assertSame(pack.scenes["Menu"], game.scenes.currentScene)
        assertEquals(1, game.scenes.openScenes.size)
    }

    @Test
    fun LoadFresh_RunningSceneWithoutAPack_IsPutBackAndLoadedOnce() {
        val game = Game("Menu', true, '", source = null)
        val restored = Scene("Menu")
        game.scenes.restoreForPlay = { scene -> restored.also { game.scenes.replaceScene(scene, it) } }
        var loads = 0
        game.sceneEvents.subscribe<SceneAction.Changed> { loads++ }

        game.frame()

        assertSame(restored, game.scenes.currentScene)
        assertEquals(1, loads)
    }

    @Test
    fun Load_WithoutSource_FindsOnlyOpenScenes() {
        val game = Game("Level", source = null)

        game.frame()

        assertEquals(listOf("load false"), game.said())
        assertSame(game.menu, game.scenes.currentScene)
    }

    @Test
    fun Load_PackCannotReadTheScene_KeepsTheMenu() {
        val game = Game("Level", object : SceneSource {
            override fun has(name: String) = true
            override fun load(name: String): Scene? = null
        })

        game.frame()

        assertEquals(listOf("load true"), game.said())
        assertSame(game.menu, game.scenes.currentScene)
        assertEquals(1, game.logger.logs.count { "Could not load scene 'Level'" in it.message })
    }

    @Test
    fun RequestScene_AnswersOnceTheSceneIsOpen_AndTheReplacedRequestGetsFalse() {
        val game = Game("Nowhere", FakePack("Level", "Other"))
        val answers = ArrayList<String>()
        fun request(name: String) = game.scripting.requestScene(name) { ok ->
            answers += "$name $ok in ${game.scenes.currentScene?.name}"
        }

        assertEquals(false, request("Nowhere"))
        assertEquals(true, request("Level"))
        assertEquals(true, request("Other"))
        assertEquals(listOf("Level false in Menu"), answers)
        game.frame()
        game.frame()

        assertEquals(listOf("Level false in Menu", "Other true in Other"), answers)
    }

    @Test
    fun RequestScene_ThatCannotBeRead_AnswersFalse() {
        val game = Game("Nowhere", object : SceneSource {
            override fun has(name: String) = name == "Level"
            override fun load(name: String): Scene? = null
        })
        val answers = ArrayList<Boolean>()

        assertEquals(true, game.scripting.requestScene("Level") { answers += it })
        game.frame()

        assertEquals(listOf(false), answers)
        assertSame(game.menu, game.scenes.currentScene)
    }

    @Test
    fun PackedScenes_NamesScenesByFileName_AndLoadsByPath() {
        val loaded = ArrayList<String>()
        val paths = listOf("Assets/Scenes/Menu.scene", "Assets\\Scenes\\Level 1.scene")
        val pack = PackedScenes(paths) { path -> loaded += path; Scene("x") }

        assertEquals(listOf(true, true, false, false), listOf("Menu", "Level 1", "Level", "Scenes").map(pack::has))
        pack.load("Level 1")
        assertEquals(null, pack.load("Other"))
        assertEquals(listOf("Assets\\Scenes\\Level 1.scene"), loaded)
    }

    private companion object {
        const val PATH = "Assets/Scripts/Menu.lua"

        fun script(target: String) =
            "function onCreate(ctx) ctx.log.info('load ' .. tostring(ctx.scene.load('$target'))) end"
    }
}
