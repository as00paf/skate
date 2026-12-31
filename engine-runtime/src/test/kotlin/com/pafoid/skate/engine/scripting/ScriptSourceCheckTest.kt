package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SceneSource
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

class ScriptSourceCheckTest {
    @TempDir
    lateinit var dir: File

    private val created = mutableListOf<String>()
    private val jobs = ArrayDeque<Runnable>()
    private val stamped = mutableListOf<String>()
    private val read = mutableListOf<String>()
    private var stamp = 1
    private var text: String? = "v1"

    private inner class TextHost : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")
        override fun load(source: ScriptSource) = ScriptLoadResult.Success(
            object : ScriptFactory {
                override fun instantiate() = object : Script {
                    override fun onCreate(ctx: ScriptContext) {
                        created += source.text
                    }
                }
            },
        )
    }

    private fun runtime() = ScriptRuntime(
        ScriptHostRegistry().apply { register(TextHost()) },
        sceneRoot = { Scene() },
        readSource = { path -> text.also { read += path } },
        reloadCheckInterval = 0f,
        sourceStamp = { path -> stamp.also { stamped += path } },
        checkExecutor = { jobs.addLast(it) },
    )

    private fun entities(vararg paths: String) = paths.map { path ->
        ScriptComponent(path).also { GameObject(path).addComponent(Transform()).addComponent(it) }
    }

    private fun runChecks() {
        while (jobs.isNotEmpty()) jobs.removeFirst().run()
    }

    @Test
    fun SourceCheck_EntitiesOfOneScriptCostOneStampOffTheFrameThreadAndNoRead() {
        val runtime = runtime()
        val components = entities("s.fake", "s.fake", "s.fake")
        runtime.update(components, DT)
        runChecks()
        stamped.clear()
        read.clear()

        runtime.update(components, DT)
        assertEquals(emptyList(), stamped, "the frame thread leaves the check to the executor")
        runChecks()
        assertEquals(listOf("s.fake"), stamped)
        assertEquals(emptyList(), read)

        stamp = 2
        text = "v2"
        runtime.update(components, DT)
        assertEquals(emptyList(), read)
        runChecks()
        runtime.update(components, DT)
        assertEquals(listOf("s.fake"), read)
        assertEquals(List(3) { "v1" } + List(3) { "v2" }, created)
    }

    @Test
    fun SourceCheck_FileThatCannotBeReadYetIsTriedAgain() {
        val runtime = runtime()
        val components = entities("s.fake")
        runtime.update(components, DT)
        runChecks()

        stamp = 2
        text = null
        repeat(2) {
            runtime.update(components, DT)
            runChecks()
        }
        text = "v2"
        repeat(2) {
            runtime.update(components, DT)
            runChecks()
        }
        runtime.update(components, DT)

        assertEquals(listOf("v1", "v2"), created)
    }

    @Test
    fun SourceCheck_CheckStartedBeforeANewerReadDoesNotBringTheOldSourceBack() {
        val runtime = runtime()
        val components = entities("s.fake")
        runtime.update(components, DT)
        stamp = 2
        text = "v2"
        runChecks()
        stamp = 3
        text = "v3"
        runtime.recompile()
        repeat(3) {
            runtime.update(components, DT)
            runChecks()
        }

        assertEquals(listOf("v1", "v3"), created)
    }

    @Test
    fun SourceCheck_EditorReloadsAnEditedFileAndAnExportedGameNeverLooks() {
        val script = File(dir, "Probe.lua").apply { writeText(logging("one")) }
        val looked = mutableListOf<String>()
        val readPaths = mutableListOf<String>()
        val logger = LoggerService()
        val scripting = ScriptingSystem(
            logger,
            compileExecutor = Executor(Runnable::run),
            readBytes = { path -> File(path).readBytes().also { readPaths += path } },
            hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) },
            sourceFile = { path -> File(path).also { looked += path } },
        )
        fun play() {
            looked.clear()
            readPaths.clear()
            val scene = Scene()
            entities(script.path, script.path).forEach { scene.addChild(checkNotNull(it.gameObject)) }
            scripting.init(scene)
            scene.isRunning = true
            scripting.update(DT)
        }
        fun said() = logger.logs.map { it.message }.filter { "SAY" in it }.map { it.substringAfter("SAY ") }

        play()
        script.writeText(logging("edited"))
        scripting.update(1f)
        assertEquals(listOf("one", "one", "edited", "edited"), said())

        scripting.sceneSource = object : SceneSource {
            override fun has(name: String) = false
            override fun load(name: String): Scene? = null
        }
        play()
        val readAtStart = readPaths.size
        script.writeText(logging("ignored in a pack"))
        repeat(5) { scripting.update(1f) }
        assertEquals(emptyList(), looked)
        assertEquals(readAtStart, readPaths.size)
        assertEquals(6, said().size)
        scripting.destroy()
    }

    private fun logging(text: String) = "function onCreate(ctx) ctx.log.info('SAY $text') end"

    private companion object {
        const val DT = 1f / 60f
    }
}
