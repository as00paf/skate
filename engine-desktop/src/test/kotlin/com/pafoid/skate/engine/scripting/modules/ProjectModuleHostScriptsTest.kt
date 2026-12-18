package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.ScriptDataTypes
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptHooks
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.ProjectScripts
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.modules.EngineHooks
import com.pafoid.skate.engine.modules.GameHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.component

class SpinnerSystem : System() {
    override fun update(dt: Float) {}
}

object MyGame : GameModule {
    override fun register(hooks: GameHooks) = hooks.component { Spinner() }
    override fun install(engine: Engine, hooks: EngineHooks) = hooks.system(SpinnerSystem())
}
"""

private fun luaRules(component: String, system: String) = """
    function register(hooks)
      hooks.component("$component", { value = 1 })
      hooks.system("$system", { "$component" }, function(ctx, dt) end)
    end
""".trimIndent()

/** The project's scripts load with its module, follow Play, and reload when `Code/` changes. */
class ProjectModuleHostScriptsTest {

    @TempDir
    lateinit var project: File

    private val errors = mutableListOf<ScriptError>()
    private val ledger = HookLedger()
    private val ktsLoads = mutableListOf<String>()
    private val hosts = ScriptHostRegistry().apply {
        register(LuaScriptHost())
        register(CountingKotlinHost(ktsLoads))
    }
    private val host by lazy { ProjectModuleHost(project, Serializer(), { errors += it }, ledger = ledger, scriptHosts = hosts) }

    @AfterEach
    fun tearDown() = host.close()

    private fun write(path: String, text: String) = File(project, path).apply { parentFile.mkdirs(); writeText(text) }

    private fun writeModule(spinner: String = SPINNER) {
        write("Code/Spinner.kt", spinner)
        write("Code/Game.kt", GAME)
    }

    private fun moduleSystemRuns(engine: Engine) = engine.systemManager.systems.any { it.javaClass.name == "game.SpinnerSystem" }

    private fun scriptSystems(engine: Engine) = engine.systemManager.systems.map { it.displayName }.filter { it.startsWith("Script: ") }

    @Test
    fun LuaScript_OpenPlayEdit_ReplacesItsRegistrations() {
        writeModule()
        val lua = write("Code/rules.lua", luaRules("Scr36Coin", "scr36.spin")).path

        // Project open: module first, then the script.
        assertTrue(host.load(emptyList()) is ProjectModuleHost.LoadResult.Loaded, "$errors")
        assertEquals(listOf("${project.name}/Code", lua), ledger.owners.toList())
        assertTrue(ScriptDataTypes.isRegistered("Scr36Coin"))

        // Play: the module's system and the script's system run.
        val engine = Engine()
        host.startPlay(engine)
        assertTrue(moduleSystemRuns(engine))
        assertEquals(listOf("Script: scr36.spin"), scriptSystems(engine))

        // The watcher sees the edit: compile + apply (the module is unchanged).
        write("Code/rules.lua", luaRules("Scr36Gem", "scr36.glow"))
        assertEquals(ProjectModuleHost.LoadResult.Unchanged, host.load(emptyList()))

        assertFalse(ScriptDataTypes.isRegistered("Scr36Coin"))
        assertTrue(ScriptDataTypes.isRegistered("Scr36Gem"))
        assertEquals(listOf("component:script:Scr36Gem"), ledger.entries(lua))
        assertEquals(listOf("Script: scr36.glow"), scriptSystems(engine))
        assertTrue(moduleSystemRuns(engine), "the module keeps running")
        assertTrue(errors.isEmpty(), "$errors")

        // Play stops: the script's system goes with the module's.
        host.stopPlay()
        assertTrue(scriptSystems(engine).isEmpty())
        assertTrue(!moduleSystemRuns(engine))
        assertTrue(ScriptDataTypes.isRegistered("Scr36Gem"), "components stay for edit mode")
    }

    @Test
    fun ScriptRemoved_IsReleased_AndCloseReleasesEverything() {
        writeModule()
        val lua = write("Code/rules.lua", luaRules("Scr36Bolt", "scr36.bolt"))
        host.load(emptyList())
        assertTrue(ScriptDataTypes.isRegistered("Scr36Bolt"))

        lua.delete()
        host.refreshScripts()
        assertFalse(ScriptDataTypes.isRegistered("Scr36Bolt"))
        assertTrue(host.scripts.paths.isEmpty())

        write("Code/rules.lua", luaRules("Scr36Bolt", "scr36.bolt"))
        host.refreshScripts()
        host.close()
        assertTrue(ledger.owners.isEmpty(), "${ledger.owners}")
        assertFalse(ScriptDataTypes.isRegistered("Scr36Bolt"))
    }

    @Test
    fun ScriptsWithoutModule_StillLoad() {
        write("Code/rules.lua", luaRules("Scr36Leaf", "scr36.leaf"))

        assertEquals(ProjectModuleHost.LoadResult.Unchanged, host.load(emptyList()))

        assertTrue(ScriptDataTypes.isRegistered("Scr36Leaf"))
        assertEquals(1, host.scripts.status().size)
    }

    @Test
    fun FailingScript_IsReportedWithItsFile_AndTheModuleStays() {
        writeModule()
        val lua = write("Code/broken.lua", "function register(hooks)\n  error('nope')\nend").path

        assertTrue(host.load(emptyList()) is ProjectModuleHost.LoadResult.Loaded)

        assertEquals(lua, errors.single().path)
        assertEquals(ProjectScripts.State.FAILED, host.scripts.status().single().state)
        assertEquals(listOf("component:game.Spinner"), ledger.entries("${project.name}/Code"))
    }

    @Test
    fun Status_FailingScript_IsALoadError_UntilItIsFixed() {
        writeModule()
        val lua = write("Code/broken.lua", "function register(hooks)\n  error('nope')\nend")
        host.load(emptyList())

        val status = host.status()
        assertEquals("game.MyGame", status.entry)
        assertTrue(status.moduleErrors.isEmpty())
        assertEquals(listOf(lua.path), status.loadErrors.map { it.path })
        assertEquals(status.loadErrors, host.loadErrors)
        assertFalse(status.ok)

        lua.writeText(luaRules("Scr37Fixed", "scr37.fixed"))
        host.refreshScripts()
        assertTrue(host.loadErrors.isEmpty(), "${host.loadErrors}")
        assertTrue(host.status().ok)
        assertEquals(ProjectScripts.State.LOADED, host.status().scripts.single().state)
    }

    @Test
    fun NewModule_ReloadsKotlinScripts_OnlyThem() {
        writeModule()
        write("Code/rules.kts", "// kts")
        write("Code/rules.lua", luaRules("Scr36Moss", "scr36.moss"))
        host.load(emptyList())
        assertEquals(1, ktsLoads.size)

        host.load(emptyList())
        assertEquals(1, ktsLoads.size, "same module, same text: nothing reloads")

        write("Code/Spinner.kt", SPINNER.replace("90f", "45f"))
        assertTrue(host.load(emptyList()) is ProjectModuleHost.LoadResult.Loaded, "$errors")
        assertEquals(2, ktsLoads.size, "the .kts compiles against the new module")
        assertTrue(ScriptDataTypes.isRegistered("Scr36Moss"))
    }

    /** Stands in for the Kotlin compiler: counts the loads. */
    private class CountingKotlinHost(private val loads: MutableList<String>) : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = ScriptLanguage.KOTLIN.extensions

        override fun load(source: ScriptSource): ScriptLoadResult {
            loads += source.path
            return ScriptLoadResult.Success(object : ScriptFactory {
                override fun instantiate(): Script = object : Script {
                    override fun onRegister(hooks: ScriptHooks) {}
                }
            })
        }
    }
}
