package com.pafoid.skate.editor.operations

import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.TestMethodOrder
import java.io.File
import kotlin.io.path.createTempDirectory

/** A package of its own: module classes register process-wide, so names must not meet another test's. */
private const val PKG = "codeopsgame"

private fun component(pkg: String = PKG) = """package $pkg

import com.pafoid.skate.engine.ecs.components.Component
import kotlinx.serialization.Serializable

@Serializable
class Coin(var value: Int = 1) : Component()
"""

/** [explode]: the system throws on line 12 of Game.kt. */
private fun game(explode: Boolean, pkg: String = PKG) = """package $pkg

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.modules.EngineHooks
import com.pafoid.skate.engine.modules.GameHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.component

class CoinSystem : System() {
    override fun update(dt: Float) {
        if ($explode) error("coin boom")
    }
}

object CoinGame : GameModule {
    override fun register(hooks: GameHooks) = hooks.component { Coin() }
    override fun install(engine: Engine, hooks: EngineHooks) = hooks.system(CoinSystem())
}
"""

/** A module whose install and first system update log on the engine they run on (CLI-45). */
private fun loggingGame(pkg: String = PKG) = """package $pkg

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.modules.EngineHooks
import com.pafoid.skate.engine.modules.GameHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.component

class CoinSystem(private val engine: Engine) : System() {
    private var ran = false
    override fun update(dt: Float) {
        if (!ran) engine.logger.log("PASS module system ran")
        ran = true
    }
}

object CoinGame : GameModule {
    override fun register(hooks: GameHooks) = hooks.component { Coin() }
    override fun install(engine: Engine, hooks: EngineHooks) {
        engine.logger.log("PASS module installed")
        hooks.system(CoinSystem(engine))
    }
}
"""

/** `code.build`, `code.status`, the module loaded at project open and `scene.run` failing on module and project-script errors. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class CodeOpsTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-code-ops").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }
    private val projectDir: File by lazy {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "CodeOps")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
            put("includeAiFiles", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
        session.projectFile.parentFile
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun write(path: String, text: String) = File(projectDir, path).apply { parentFile.mkdirs() }.writeText(text)

    private fun build(): OpResult.Ok {
        val result = CodeOps.build.invoke(session, JsonObject(emptyMap()))
        assertTrue(result is OpResult.Ok, "$result")
        return result as OpResult.Ok
    }

    private fun status(): JsonObject = (CodeOps.status.invoke(session, JsonObject(emptyMap())) as OpResult.Ok).data.jsonObject

    private fun run(frames: Int = 3): OpResult = QueryOps.sceneRun.invoke(session, buildJsonObject { put("frames", frames) })

    @Test
    @Order(1)
    fun Build_WithNoCode_IsOk_AndStatusShowsNoModule() {
        projectDir
        val result = build()
        assertFalse(result.hasErrors, "${result.data}")
        assertTrue(result.data.jsonObject.getValue("ok").jsonPrimitive.boolean)
        assertFalse(status().getValue("module").jsonObject.getValue("loaded").jsonPrimitive.boolean)
    }

    @Test
    @Order(2)
    fun Build_LoadsTheModule_StatusListsWhatItRegistered_AndSceneRunPlaysItsSystems() {
        write("Code/Coin.kt", component())
        write("Code/Game.kt", game(explode = false))
        write("Code/hud.lua", "-- a project script")
        val result = build()
        val data = result.data.jsonObject
        assertFalse(result.hasErrors, "$data")
        assertEquals("$PKG.CoinGame", data.getValue("entry").jsonPrimitive.content)
        assertNotNull(data.getValue("key").jsonPrimitive.content)
        assertEquals(0, data.getValue("errors").jsonArray.size)

        val status = status()
        assertTrue(status.getValue("module").jsonObject.getValue("loaded").jsonPrimitive.boolean)
        val components =
            status.getValue("registered").jsonObject.getValue("components").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("$PKG.Coin"), components)
        assertEquals(
            0,
            status.getValue("registered").jsonObject.getValue("systems").jsonArray.size,
            "systems are installed in Play only",
        )
        val scripts =
            status.getValue("projectScripts").jsonArray.map { it.jsonObject.getValue("path").jsonPrimitive.content }
        assertEquals(listOf("Code/hud.lua"), scripts)
        assertEquals(
            "loaded",
            status.getValue("projectScripts").jsonArray.single().jsonObject.getValue("state").jsonPrimitive.content,
        )
        assertTrue(status.getValue("ok").jsonPrimitive.boolean)

        assertTrue(run() is OpResult.Ok, "a module system that does not throw")
        assertFalse(session.moduleHost.orFail().isPlaying, "install is released after the run")
    }

    @Test
    @Order(3)
    fun SceneRun_Fails_WhenAModuleSystemThrows_WithItsFileAndLine() {
        write("Code/Game.kt", game(explode = true))
        assertFalse(build().hasErrors)
        val result = run()
        assertTrue(result is OpResult.Failed, "$result")
        val message = (result as OpResult.Failed).message
        assertTrue("Code/Game.kt:12" in message && "coin boom" in message, message)
        write("Code/Game.kt", game(explode = false))
        assertFalse(build().hasErrors)
    }

    @Test
    @Order(4)
    fun Build_ReportsCompileErrorsWithPathAndLine_KeepsTheOldModule_AndSceneRunFails() {
        val loadedKey = session.moduleHost.orFail().key
        write("Code/Broken.kt", "package $PKG\n\nval broken: Int = \"not an int\"\n")
        val result = build()
        assertTrue(result.hasErrors)
        val data = result.data.jsonObject
        assertFalse(data.getValue("ok").jsonPrimitive.boolean)
        val error = data.getValue("errors").jsonArray.first().jsonObject
        assertEquals("Code/Broken.kt", error.getValue("path").jsonPrimitive.content)
        assertEquals(3, error.getValue("line").jsonPrimitive.int)
        assertEquals(loadedKey, session.moduleHost.orFail().key, "the previous module keeps running")
        assertEquals(1, status().getValue("module").jsonObject.getValue("lastErrors").jsonArray.size)

        val run = run()
        assertTrue(run is OpResult.Failed && "Code/Broken.kt:3" in run.message, "$run")
        File(projectDir, "Code/Broken.kt").delete()
        assertFalse(build().hasErrors)
        assertTrue(run() is OpResult.Ok)
    }

    @Test
    @Order(5)
    fun AFailingLuaProjectScript_ShowsInStatus_AndFailsSceneRun_UntilFixed() {
        write("Code/broken.lua", "function register(hooks)\n  error('lua nope')\nend\n")
        val status = status()
        assertFalse(status.getValue("ok").jsonPrimitive.boolean, "$status")
        val broken = status.getValue("projectScripts").jsonArray.map { it.jsonObject }
            .single { it.getValue("path").jsonPrimitive.content == "Code/broken.lua" }
        assertEquals("failed", broken.getValue("state").jsonPrimitive.content)
        val error = broken.getValue("errors").jsonArray.single().jsonObject
        assertEquals("Code/broken.lua", error.getValue("path").jsonPrimitive.content)
        assertTrue("lua nope" in error.getValue("message").jsonPrimitive.content, "$error")
        assertEquals(
            0,
            status.getValue("module").jsonObject.getValue("lastErrors").jsonArray.size,
            "the module still builds",
        )

        val run = run()
        assertTrue(run is OpResult.Failed && "Code/broken.lua" in run.message && "lua nope" in run.message, "$run")

        write("Code/broken.lua", "-- fixed\n")
        assertTrue(run() is OpResult.Ok, "the script loads again at the next run, with no code.build")
        assertTrue(status().getValue("ok").jsonPrimitive.boolean)
        File(projectDir, "Code/broken.lua").delete()
    }

    /** CLI-45: `scene.run --clients 2` installs the game module on the host and both clients, and releases it after. */
    @Test
    @Order(6)
    fun SceneRunClients_InstallsTheModuleOnEveryPeer_AndReleasesIt() {
        write("Code/Game.kt", loggingGame())
        assertFalse(build().hasErrors)
        val before = session.engine.logger.logs.size
        try {
            val result = QueryOps.sceneRun.invoke(session, buildJsonObject { put("frames", 5); put("clients", 2) })
            assertTrue(result is OpResult.Ok, "$result")
            val logs = session.engine.logger.logs.drop(before).map { it.message }
            listOf("[Host] ", "[Client 1] ", "[Client 2] ").forEach { peer ->
                listOf("PASS module installed", "PASS module system ran").forEach { line ->
                    assertEquals(1, logs.count { it == peer + line }, "$peer$line once: $logs")
                }
            }
            val module = session.moduleHost.orFail()
            assertFalse(module.isPlaying, "every peer released the module")
            assertTrue(module.playEngines.isEmpty())
        } finally {
            write("Code/Game.kt", game(explode = false))
            assertFalse(build().hasErrors)
        }
    }

    @Test
    @Order(7)
    fun ASessionOpenedOnTheProject_LoadsTheModuleAtOpen_AndClosingReleasesIt() {
        // The module's types register process-wide: the project is open in one session at a time.
        session.close()
        assertEquals(null, session.moduleHost, "closing the project released the module")
        val reopened = headlessEditorSession(projectDir) { _, _ -> }
        try {
            assertEquals("$PKG.CoinGame", reopened.moduleHost.orFail().entry, "loaded at open, before any code.build")
        } finally {
            reopened.close()
        }
    }
}
