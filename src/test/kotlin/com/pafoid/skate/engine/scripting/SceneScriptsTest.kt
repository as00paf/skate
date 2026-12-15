package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptInput
import com.pafoid.skate.engine.scripting.runtime.SceneScripts
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The headless runner `scene.run` drives a scene copy's scripts with. */
class SceneScriptsTest {

    private val logger = LoggerService()

    private fun scripts(sources: Map<String, String>): Pair<Scene, SceneScripts> {
        val scene = Scene("arena")
        sources.keys.forEach { path ->
            scene.addChild(GameObject(path.substringAfterLast('/')).addComponent(Transform()).addComponent(ScriptComponent(path)))
        }
        val runner = SceneScripts(
            scene,
            readBytes = { sources[it]?.toByteArray() },
            logger = logger,
            hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) },
        )
        return scene to runner
    }

    private fun said() = logger.logs.map { it.message.substringAfter("] ") }

    @Test
    fun Update_RunsEveryScriptFromTheFirstFrame_WithoutErrors() {
        val (scene, runner) = scripts(mapOf("Assets/Scripts/Hello.lua" to "function onUpdate(ctx, dt) ctx.log.info('tick') end"))
        scene.start()
        runner.update(1f / 60f)
        runner.update(1f / 60f)
        runner.close()

        assertEquals(listOf("tick", "tick"), said(), "compiled on the caller's thread, so frame 1 runs it")
        assertEquals(emptyList(), runner.errors)
    }

    @Test
    fun Update_CollectsAThrowWithFileAndLine_AndKeepsTheOtherScriptsRunning() {
        val boom = "Assets/Scripts/Boom.lua"
        val (scene, runner) = scripts(
            mapOf(
                boom to "function onUpdate(ctx, dt)\n  error('kaboom')\nend",
                "Assets/Scripts/Fine.lua" to "function onUpdate(ctx, dt) ctx.log.info('fine') end",
            ),
        )
        scene.start()
        repeat(3) { runner.update(1f / 60f) }
        runner.close()

        val error = runner.errors.single()
        assertEquals(boom, error.path, "reported once: the failing script is disabled")
        assertEquals(2, error.line)
        assertTrue("kaboom" in error.message, error.message)
        assertEquals(listOf("fine", "fine", "fine"), said().filter { "kaboom" !in it }, "the error is also logged")
    }

    @Test
    fun Update_ReportsCompileErrorsAndMissingFiles() {
        val (scene, runner) = scripts(mapOf("Assets/Scripts/Broken.lua" to "function onUpdate(ctx, dt"))
        scene.addChild(GameObject("Ghost").addComponent(Transform()).addComponent(ScriptComponent("Assets/Scripts/Missing.lua")))
        scene.start()
        runner.update(1f / 60f)

        assertEquals(setOf("Assets/Scripts/Broken.lua", "Assets/Scripts/Missing.lua"), runner.errors.map { it.path }.toSet())
    }

    @Test
    fun Update_ScriptsReadTheGivenServicesInput() {
        val scene = Scene("arena")
        scene.addChild(GameObject("Reader").addComponent(Transform()).addComponent(ScriptComponent("Assets/Scripts/Reader.lua")))
        val input = object : ScriptInput by NoOpScriptInput {
            override fun isActionDown(name: String) = name == "Jump"
        }
        val runner = SceneScripts(
            scene,
            readBytes = { "function onUpdate(ctx, dt) ctx.log.info(tostring(ctx.input.isActionDown('Jump'))) end".toByteArray() },
            logger = logger,
            hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) },
            services = ScriptServices(input = input),
        )
        scene.start()
        runner.update(1f / 60f)
        runner.close()

        assertEquals(listOf("true"), said())
    }

    @Test
    fun Update_RunsNothingUntilTheSceneStarts() {
        val (_, runner) = scripts(mapOf("Assets/Scripts/Boom.lua" to "function onUpdate(ctx, dt) error('kaboom') end"))
        runner.update(1f / 60f)

        assertEquals(emptyList(), runner.errors)
    }
}
