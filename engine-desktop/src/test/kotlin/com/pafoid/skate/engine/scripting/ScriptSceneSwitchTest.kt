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
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import io.mockk.mockk
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

/** The script says the scene's name, asks for a scene that does not exist, then for the Level. */
class ScriptSceneSwitchTest {

    private object Pack : SceneSource {
        override fun has(name: String) = name == "Level"
        override fun load(name: String): Scene = Scene(name)
    }

    private fun play(path: String, source: String, host: ScriptHost) {
        val logger = LoggerService()
        val events = EventSystem()
        val errors = ArrayList<ScriptErrorEvent>()
        events.subscribe<ScriptErrorEvent> { errors += it }
        val scenes = SceneManager(
            mockk(relaxed = true), EventSystem(), Serializer(AssetPaths()),
            mockk(relaxed = true), mockk(relaxed = true),
        )
        val scripting = ScriptingSystem(
            logger, events,
            sceneManager = scenes,
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        ).also { it.sceneSource = Pack }
        val menu = Scene("Menu")
        menu.addChild(GameObject("Director").addComponent(Transform()).addComponent(ScriptComponent(path)))
        scenes.openScene(menu)
        scripting.init(menu)
        menu.isRunning = true

        scripting.update(1f / 60f)

        assertEquals(emptyList(), errors.map { it.error })
        assertEquals("in Menu false true", logger.logs.map { it.message.substringAfter("] ") }.first { "in " in it })
        assertEquals("Level", scenes.currentScene?.name)
    }

    @Test
    fun LuaScript_ReadsTheScenesName_AndSwitchesScenes() = play(
        "Assets/Scripts/Menu.lua",
        """
        function onCreate(ctx)
          local s = ctx.scene
          ctx.log.info("in " .. s.name .. " " .. tostring(s.load("Nowhere")) .. " " .. tostring(s.load("Level", true)))
        end
        """.trimIndent(),
        LuaScriptHost(),
    )

    @Test
    fun TypeScript_ReadsTheScenesName_AndSwitchesScenes() = play(
        "Assets/Scripts/Menu.ts",
        """
        export function onCreate(ctx: any) {
          const s = ctx.scene;
          ctx.log.info("in " + s.name + " " + s.load("Nowhere") + " " + s.load("Level", true));
        }
        """.trimIndent(),
        TypeScriptHost(),
    )
}
