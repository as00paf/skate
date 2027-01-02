package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptInput
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptPhysics
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.Executor
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Runs the loading screen of `docs/scripting-api.md` in each language, on the engine's own preloader. */
class ScriptPreloadHostsTest {
    @TempDir
    lateinit var project: File

    private val engine = Engine()
    private val bar = UIProgressBarComponent()
    private val errors = mutableListOf<String>()
    private var previous: RhiDevice? = null

    @BeforeTest
    fun fakeDevice() {
        previous = RhiContext.device
        RhiContext.device = FakeRhiDevice()
        engine.serializer.assetPaths.projectRoot = project
        engine.eventSystem.subscribe<ScriptErrorEvent> { errors += it.error.toString() }
    }

    @AfterTest
    fun restoreDevice() {
        engine.jobSystem.destroy()
        RhiContext.device = previous
    }

    private fun file(path: String, text: String) =
        File(project, path).apply { parentFile.mkdirs() }.writeText(text)

    private fun rider(name: String) {
        file("Assets/Models/$name.obj", TRIANGLE)
        val go = GameObject(name).addComponent(RenderComponent(`3dModel`("Assets/Models/$name.obj")))
        val target = File(project, "Assets/Prefabs/$name.prefab").apply { parentFile.mkdirs() }
        PrefabStore(engine.serializer).save(PrefabService(engine.serializer).createAsset(name, go), target)
    }

    private fun title(host: ScriptHost, path: String, source: String): ScriptingSystem {
        val screen = GameObject("Screen").addComponent(Transform()).addComponent(RenderComponent())
            .addComponent(ScriptComponent(path))
        val title = Scene("Title")
        title.addChild(GameObject("LoadingBar").addComponent(bar))
        title.addChild(screen)
        engine.sceneManager.openScene(Scene("Level1"))
        engine.sceneManager.openScene(title)
        title.isRunning = true
        return ScriptingSystem(
            engine.logger, engine.eventSystem,
            engine.scriptServices(NoOpScriptInput, NoOpScriptPhysics),
            sceneManager = engine.sceneManager,
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        ).also { it.init(title) }
    }

    private fun runUntil(scripts: ScriptingSystem, done: () -> Boolean) {
        val end = System.nanoTime() + WAIT_NANOS
        while (!done() && errors.isEmpty() && System.nanoTime() < end) {
            scripts.update(FRAME)
            engine.looks.update()
            engine.preloads.update()
            Thread.sleep(1)
        }
        assertEquals(emptyList(), errors)
        assertTrue(done(), "nothing happened")
    }

    private fun loadingScreen(host: ScriptHost, language: String, extension: String) {
        rider("RiderA")
        val docs = sequenceOf("../$DOCS", DOCS).map(::File).first { it.isFile }.readText().replace("\r\n", "\n")
        val example = docs.substringAfter("\n$HEADING").substringAfter("```$language\n").substringBefore("```")
        val scripts = title(host, "Assets/Scripts/Loading.$extension", example)
        val shown = mutableListOf<Float>()

        runUntil(scripts) {
            shown += bar.value
            engine.sceneManager.currentScene?.name == "Level1"
        }

        assertEquals(shown.sorted(), shown)
        assertTrue(shown.last() > 0f, "$shown")
        val warnings = engine.logger.logs.map { it.message }.filter { "Loading.$extension" in it }
        assertTrue(warnings.single().contains("RiderB.prefab"), "$warnings")
    }

    @Test
    fun Kotlin_LoadingScreenOfTheDocs_LoadsThenEntersTheLevel() =
        loadingScreen(KotlinScriptHost(), "kotlin", "kts")

    @Test
    fun Lua_LoadingScreenOfTheDocs_LoadsThenEntersTheLevel() = loadingScreen(LuaScriptHost(), "lua", "lua")

    @Test
    fun TypeScript_LoadingScreenOfTheDocs_LoadsThenEntersTheLevel() {
        val host = TypeScriptHost()
        try {
            loadingScreen(host, "typescript", "ts")
        } finally {
            host.close()
        }
    }

    /** The scripting system used to drop the engine's look loader, so a script's setModel did nothing in a game. */
    @Test
    fun SetModel_InTheEnginesScripts_ShowsTheModel() {
        file("Assets/Models/sled.obj", TRIANGLE)
        val source = """
            function onCreate(ctx) ctx.entity.getComponent("Renderer").setModel("Assets/Models/sled.obj") end
        """.trimIndent()
        val scripts = title(LuaScriptHost(), "Assets/Scripts/Sled.lua", source)
        val screen = assertNotNull(engine.sceneManager.currentScene).children.single { it.name == "Screen" }
        val render = screen.components.filterIsInstance<RenderComponent>().single()

        runUntil(scripts) { render.model?.path?.endsWith("sled.obj") == true }
    }

    private companion object {
        const val DOCS = "docs/scripting-api.md"
        const val HEADING = "## Loading prefabs ahead: a loading screen"
        const val TRIANGLE = "v 0 0 0\nv 1 0 0\nv 0 1 0\nvn 0 0 1\nvt 0 0\nf 1/1/1 2/1/1 3/1/1\n"
        const val FRAME = 1f / 60f
        const val WAIT_NANOS = 30_000_000_000L
    }
}
