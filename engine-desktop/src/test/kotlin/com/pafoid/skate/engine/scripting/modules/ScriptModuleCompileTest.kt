package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptModule
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

private const val SPINNER = """package game

import com.pafoid.skate.engine.ecs.components.Component
import kotlinx.serialization.Serializable

@Serializable
class Spinner(var degreesPerSecond: Float = 90f) : Component()
"""

private const val GAME = """package game

import com.pafoid.skate.engine.modules.GameHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.component

object MyGame : GameModule {
    override fun register(hooks: GameHooks) = hooks.component { Spinner() }
}
"""

/** An entity script that names a module component: it only compiles against the module. */
private const val SCRIPT = """
val made = game.Spinner(30f)
onCreate { ctx -> ctx.log.info("spins at " + made.degreesPerSecond) }
"""

class ScriptModuleCompileTest {

    @TempDir
    lateinit var project: File

    @TempDir
    lateinit var scriptCache: File

    private val errors = mutableListOf<ScriptError>()
    private val modules by lazy { ProjectModuleHost(project, Serializer(), { errors += it }, ledger = HookLedger()) }
    private var module: ScriptModule? = null
    private val scripts by lazy { KotlinScriptHost(cacheDir = { scriptCache }, sharedCacheDir = null, module = { module }) }

    @AfterEach
    fun tearDown() = modules.close()

    private fun write(path: String, text: String) = File(project, path).apply { parentFile.mkdirs(); writeText(text) }

    private fun loadModule(spinner: String = SPINNER): ScriptModule {
        write("Code/Spinner.kt", spinner)
        write("Code/Game.kt", GAME)
        val result = modules.load(emptyList())
        assertTrue(result is ProjectModuleHost.LoadResult.Loaded, "module: $result, errors: $errors")
        val bound = modules.scriptModule
        assertNotNull(bound)
        module = bound
        return bound.orFail()
    }

    private fun instantiate(source: String): Script {
        val result = scripts.load(ScriptSource("Assets/Scripts/wheel.kts", source))
        assertTrue(result is ScriptLoadResult.Success, "script: $result")
        return (result as ScriptLoadResult.Success).factory.instantiate()
    }

    private fun Script.made(): Any = javaClass.getMethod("getMade").invoke(this)

    @Test
    fun EntityScript_UsingAModuleComponent_FailsWithoutTheModuleAndCompilesWithIt() {
        val without = scripts.load(ScriptSource("Assets/Scripts/wheel.kts", SCRIPT))
        assertTrue(without is ScriptLoadResult.Failure, "without the module: $without")

        val bound = loadModule()
        val made = instantiate(SCRIPT).made()

        assertEquals("game.Spinner", made.javaClass.name)
        assertSame(bound.classLoader, made.javaClass.classLoader)
    }

    @Test
    fun EntityScript_AfterAModuleChange_RecompilesAgainstTheNewModule() {
        loadModule()
        instantiate(SCRIPT)
        val sameModule = scripts.compilations
        instantiate(SCRIPT)
        assertEquals(sameModule, scripts.compilations, "same source and module: memory cache")

        val usesLabel = SCRIPT.replace("made.degreesPerSecond", "made.label")
        assertTrue(scripts.load(ScriptSource("Assets/Scripts/wheel.kts", usesLabel)) is ScriptLoadResult.Failure)

        val next = loadModule(SPINNER.replace("var degreesPerSecond: Float = 90f", "var degreesPerSecond: Float = 90f, var label: String = \"x\""))
        val before = scripts.compilations
        val made = instantiate(SCRIPT).made()

        assertEquals(before + 1, scripts.compilations, "a new module key misses every cache")
        assertSame(next.classLoader, made.javaClass.classLoader)
        assertSame(next.classLoader, instantiate(usesLabel).made().javaClass.classLoader)
        assertTrue(File(scriptCache, com.pafoid.skate.engine.scripting.host.compiledJarName(SCRIPT, next.key)).isFile)
    }

    @Test
    fun Recompile_ReloadsRunningScriptsThatPassTheFilterOnly() {
        val loads = mutableListOf<String>()
        val host = object : ScriptHost {
            override val language = ScriptLanguage.LUA
            override val fileExtensions = setOf("fake")
            override fun load(source: ScriptSource): ScriptLoadResult {
                loads += source.path
                return ScriptLoadResult.Success(object : ScriptFactory {
                    override fun instantiate() = object : Script {
                        override fun onCreate(ctx: ScriptContext) {}
                    }
                })
            }
        }
        val runtime = ScriptRuntime(ScriptHostRegistry().apply { register(host) }, sceneRoot = { Scene() }, readSource = { "src" })
        val components = listOf("a.fake", "b.fake").map { path ->
            ScriptComponent(path).also { GameObject(path).apply { addComponent(Transform()); addComponent(it) } }
        }
        runtime.update(components, 1f / 60f)
        loads.clear()

        runtime.recompile { it == "a.fake" }
        runtime.update(components, 1f / 60f)

        assertEquals(listOf("a.fake"), loads)
        runtime.stop()
    }
}
