package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.GameComponents
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.host.ScriptError
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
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

private const val SPINNER_V2 = """package game

import com.pafoid.skate.engine.ecs.components.Component
import kotlinx.serialization.Serializable

@Serializable
class Spinner(var degreesPerSecond: Float = 90f, var label: String = "new") : Component()
"""

// The throw is on line 13: the error must name it.
private const val GAME = """package game

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.modules.EngineHooks
import com.pafoid.skate.engine.modules.GameHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.component

class SpinnerSystem(private val explode: Boolean = false) : System() {
    var destroyed = false
    override fun update(dt: Float) {
        if (explode) error("boom")
    }
    override fun destroy() { destroyed = true }
}

object MyGame : GameModule {
    override fun register(hooks: GameHooks) = hooks.component { Spinner() }
    override fun install(engine: Engine, hooks: EngineHooks) = hooks.system(SpinnerSystem(EXPLODE))
}

const val EXPLODE = false
"""

// First runs after Second although it is installed first: runsAfter names a module system type.
private const val ORDERED_GAME = """package game

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.modules.EngineHooks
import com.pafoid.skate.engine.modules.GameHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.component

class First : System() {
    override val runsAfter = listOf(Second::class)
}

class Second : System()

object MyGame : GameModule {
    override fun register(hooks: GameHooks) = hooks.component { Spinner() }
    override fun install(engine: Engine, hooks: EngineHooks) {
        hooks.system(First())
        hooks.system(Second())
    }
}
"""

// One install per engine: each engine gets its own system, and a Ping published on an engine reaches that
// engine's handler.
private const val PING_GAME = """package game

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.modules.EngineHooks
import com.pafoid.skate.engine.modules.GameHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.component

class Ping(val seen: MutableList<Any>) : Event("ping")

object MyGame : GameModule {
    override fun register(hooks: GameHooks) = hooks.component { Spinner() }
    override fun install(engine: Engine, hooks: EngineHooks) {
        hooks.system(SpinnerSystem())
        hooks.on(Ping::class) { it.seen += engine }
    }
}
"""

private const val SPINNER_SYSTEM = """package game

import com.pafoid.skate.engine.ecs.systems.System

class SpinnerSystem : System()
"""

class ProjectModuleHostTest {

    @TempDir
    lateinit var project: File

    private val errors = mutableListOf<ScriptError>()
    private val ledger = HookLedger()
    private val host by lazy { ProjectModuleHost(project, Serializer(), { errors += it }, ledger = ledger) }

    @AfterEach
    fun tearDown() = host.close()

    private fun write(path: String, text: String) = File(project, path).apply { parentFile.mkdirs(); writeText(text) }

    private fun writeModule(spinner: String = SPINNER, explode: Boolean = false) {
        write("Code/Spinner.kt", spinner)
        write("Code/Game.kt", GAME.replace("const val EXPLODE = false", "const val EXPLODE = $explode"))
    }

    private fun sceneWithSpinner(degrees: Float): Pair<Scene, GameObject> {
        val scene = Scene("S")
        val go = GameObject("Wheel")
        scene.addChild(go)
        go.components += MissingComponent("game.Spinner", JsonObject(mapOf("degreesPerSecond" to JsonPrimitive(degrees))))
        return scene to go
    }

    private fun loaded(scenes: List<Scene>): ProjectModuleHost.LoadResult.Loaded {
        val result = host.load(scenes)
        assertTrue(result is ProjectModuleHost.LoadResult.Loaded, "loaded: $result, errors: $errors")
        return result as ProjectModuleHost.LoadResult.Loaded
    }

    private fun spinnerSystem(engine: Engine): System = engine.systemManager.systems.single { it.javaClass.name == "game.SpinnerSystem" }

    private fun spinnerOf(go: GameObject): Component = go.components.single { it.javaClass.name == "game.Spinner" }

    private fun Component.prop(name: String): Any? = javaClass.getMethod("get" + name.replaceFirstChar(Char::uppercase)).invoke(this)

    private fun Component.set(name: String, value: Any) {
        javaClass.methods.single { it.name == "set" + name.replaceFirstChar(Char::uppercase) }.invoke(this, value)
    }

    @Test
    fun Load_AtProjectOpen_RegistersComponentTypesAndRestoresMissingComponents() {
        writeModule()
        val (scene, go) = sceneWithSpinner(45f)

        val result = loaded(listOf(scene))

        assertEquals("game.MyGame", result.entry)
        assertEquals(1, result.replaced)
        val spinner = spinnerOf(go)
        assertEquals(45f, spinner.prop("degreesPerSecond"))
        assertSame(go, spinner.gameObject)
        assertTrue(GameComponents.all.any { it.type.java === spinner.javaClass })
        assertEquals(listOf("component:game.Spinner"), ledger.entries("${project.name}/Code"))
        assertTrue(errors.isEmpty(), "$errors")
    }

    @Test
    fun Reload_KeepsFieldValuesAndUsesTheNewClasses() {
        writeModule()
        val (scene, go) = sceneWithSpinner(45f)
        loaded(listOf(scene))
        val old = spinnerOf(go)
        old.set("degreesPerSecond", 12f)

        writeModule(SPINNER_V2)
        val result = loaded(listOf(scene))

        val now = spinnerOf(go)
        assertEquals(1, result.replaced)
        assertNotSame(old.javaClass, now.javaClass)
        assertEquals(12f, now.prop("degreesPerSecond"))
        assertEquals("new", now.prop("label"))
        assertEquals(old.uId, now.uId)
        assertNull(old.gameObject)
    }

    @Test
    fun Reload_SameSources_IsUnchanged() {
        writeModule()
        loaded(emptyList())
        assertEquals(ProjectModuleHost.LoadResult.Unchanged, host.load(emptyList()))
    }

    @Test
    fun Reload_FailingCompile_KeepsTheOldModuleAndReportsTheFile() {
        writeModule()
        val (scene, go) = sceneWithSpinner(45f)
        loaded(listOf(scene))
        val before = spinnerOf(go)
        val key = host.key

        write("Code/Spinner.kt", SPINNER.replace("90f", "\"ninety\""))
        val result = host.load(listOf(scene))

        assertTrue(result is ProjectModuleHost.LoadResult.Failed, "$result")
        assertEquals(key, host.key)
        assertSame(before, spinnerOf(go))
        assertTrue(GameComponents.isRegistered(before::class))
        assertTrue(errors.isNotEmpty() && errors.all { it.path == "Code/Spinner.kt" }, "$errors")
    }

    @Test
    fun Play_ThrowingSystem_IsDisabledAndReportedWithFileAndLine() {
        writeModule(explode = true)
        loaded(emptyList())
        val engine = Engine()
        host.startPlay(engine)
        val system = spinnerSystem(engine)

        engine.systemManager.update(1f / 60f)
        engine.systemManager.update(1f / 60f)

        assertFalse(system.enabled)
        assertTrue(engine.systemManager.isFailed(system))
        val error = errors.single()
        assertEquals("Code/Game.kt", error.path)
        assertEquals(13, error.line)
        assertTrue(error.message.contains("boom"), error.message)
    }

    @Test
    fun Status_ThrowingSystem_IsARunError_ClearedByTheNextPlay() {
        writeModule(explode = true)
        loaded(emptyList())
        val engine = Engine()
        host.startPlay(engine)
        engine.systemManager.update(1f / 60f)

        val status = host.status()
        assertEquals(listOf("game.SpinnerSystem"), status.failedSystems)
        assertEquals(listOf("Code/Game.kt"), status.runErrors.map { it.path })
        assertTrue(status.loadErrors.isEmpty(), "a run error does not stop the next Play")
        assertFalse(status.ok)

        host.stopPlay()
        assertEquals(listOf("game.SpinnerSystem"), host.status().failedSystems, "kept after Play for code.status")
        host.startPlay(Engine())
        assertTrue(host.status().failedSystems.isEmpty())
        assertTrue(host.status().ok)
    }

    @Test
    fun StopPlay_RemovesAndDestroysModuleSystems() {
        writeModule()
        loaded(emptyList())
        val engine = Engine()
        host.startPlay(engine)
        val system = spinnerSystem(engine)

        host.stopPlay()

        assertTrue(engine.systemManager.systems.none { it === system })
        assertEquals(true, system.javaClass.getMethod("getDestroyed").invoke(system))
    }

    @Test
    fun Play_ModuleSystems_OrderByRunsAfter() {
        write("Code/Spinner.kt", SPINNER)
        write("Code/Game.kt", ORDERED_GAME)
        loaded(emptyList())
        val engine = Engine()
        host.startPlay(engine)

        engine.systemManager.update(1f / 60f)

        val names = engine.systemManager.systems.map { it.javaClass.name }.filter { it.startsWith("game.") }
        assertEquals(listOf("game.Second", "game.First"), names)
        assertTrue(errors.isEmpty(), "$errors")
    }

    @Test
    fun Play_SameSystemTypeTwice_IsAConflictWithTheModule() {
        write("Code/Spinner.kt", SPINNER)
        write("Code/Game.kt", ORDERED_GAME.replace("hooks.system(Second())", "hooks.system(First())"))
        loaded(emptyList())
        val engine = Engine()
        host.startPlay(engine)

        // install is all or nothing: the first First is removed again.
        assertTrue(engine.systemManager.systems.none { it.javaClass.name == "game.First" })
        val message = errors.single().message
        assertTrue(message.contains("game.First") && message.contains("${project.name}/Code (Play)"), message)
    }

    @Test
    fun Reload_BackToTheLoadedSources_ClearsTheFailedBuildErrors() {
        writeModule()
        loaded(emptyList())
        write("Code/Spinner.kt", SPINNER.replace("90f", "\"ninety\""))
        assertTrue(host.load(emptyList()) is ProjectModuleHost.LoadResult.Failed)
        assertTrue(host.lastErrors.isNotEmpty())
        assertTrue(host.loadErrors.isNotEmpty())

        writeModule()
        assertEquals(ProjectModuleHost.LoadResult.Unchanged, host.load(emptyList()))

        assertTrue(host.lastErrors.isEmpty(), "${host.lastErrors}")
        assertTrue(host.status().ok)
    }

    @Test
    fun ReloadInPlay_LeavesNoReferenceToTheOldLoader() {
        writeModule()
        val (scene, go) = sceneWithSpinner(45f)
        loaded(listOf(scene))
        val engine = Engine()
        host.startPlay(engine)
        val oldLoader = host.classLoader!!

        writeModule(SPINNER_V2)
        loaded(listOf(scene))

        val newLoader = host.classLoader!!
        assertNotSame(oldLoader, newLoader)
        assertSame(newLoader, spinnerOf(go).javaClass.classLoader)
        assertTrue(go.components.none { it.javaClass.classLoader === oldLoader })
        assertTrue(GameComponents.all.none { it.type.java.classLoader === oldLoader })
        val systems = engine.systemManager.systems
        assertTrue(systems.none { it.javaClass.classLoader === oldLoader })
        assertEquals(1, systems.count { it.javaClass.classLoader === newLoader })
        assertEquals(listOf("system:game.SpinnerSystem"), ledger.entries("${project.name}/Code (Play)"))
    }

    @Test
    fun Unload_NoCodeLeft_TurnsModuleComponentsIntoMissingComponents() {
        writeModule()
        val (scene, go) = sceneWithSpinner(45f)
        loaded(listOf(scene))
        spinnerOf(go).set("degreesPerSecond", 7f)
        File(project, "Code").deleteRecursively()

        val result = host.load(listOf(scene))

        assertEquals(ProjectModuleHost.LoadResult.Unloaded(1), result)
        val missing = go.components.filterIsInstance<MissingComponent>().single()
        assertEquals("game.Spinner", missing.typeName)
        assertEquals(7f, (missing.rawJson["degreesPerSecond"] as JsonPrimitive).content.toFloat())
        assertNull(host.entry)
    }
    private fun writePingModule() {
        write("Code/Spinner.kt", SPINNER)
        write("Code/SpinnerSystem.kt", SPINNER_SYSTEM)
        write("Code/Game.kt", PING_GAME)
    }

    /** Publishes a game.Ping on [engine]; returns the engines whose handler saw it. */
    private fun ping(engine: Engine): List<Any> {
        val seen = mutableListOf<Any>()
        val type = host.classLoader!!.loadClass("game.Ping")
        engine.eventSystem.publish(type.getConstructor(MutableList::class.java).newInstance(seen) as Event)
        return seen
    }

    @Test
    fun JoinPlay_InstallsTheModuleOnEveryEngine_EachHookFiresOnItsOwnEngine() {
        writePingModule()
        loaded(emptyList())
        val server = Engine()
        val clients = listOf(Engine(), Engine())

        host.startPlay(server)
        clients.forEach(host::joinPlay)

        assertEquals(listOf(server) + clients, host.playEngines)
        (listOf(server) + clients).forEach { engine ->
            assertEquals(1, engine.systemManager.systems.count { it.javaClass.name == "game.SpinnerSystem" })
            assertEquals(listOf<Any>(engine), ping(engine))
        }
        val owner = "${project.name}/Code (Play"
        assertEquals(setOf("$owner)", "$owner 1)", "$owner 2)"), ledger.owners.filter { it.startsWith(owner) }.toSet())
        assertTrue(errors.isEmpty(), "$errors")
    }

    @Test
    fun StopPlayOfOneEngine_ReleasesOnlyThatEngine() {
        writePingModule()
        loaded(emptyList())
        val server = Engine()
        val client = Engine()
        host.startPlay(server)
        host.joinPlay(client)

        host.stopPlay(client)

        assertTrue(client.systemManager.systems.none { it.javaClass.name == "game.SpinnerSystem" })
        assertTrue(ping(client).isEmpty())
        assertEquals(listOf<Any>(server), ping(server))
        assertTrue(host.isPlaying)

        host.stopPlay(server)
        assertFalse(host.isPlaying)
        assertTrue(server.systemManager.systems.none { it.javaClass.name == "game.SpinnerSystem" })
    }

    @Test
    fun StopPlay_ReleasesEveryEngine_AndStartPlayReplacesJoinedEngines() {
        writePingModule()
        loaded(emptyList())
        val server = Engine()
        val client = Engine()
        host.startPlay(server)
        host.joinPlay(client)
        host.joinPlay(client)

        host.startPlay(Engine())
        assertTrue(ping(client).isEmpty() && ping(server).isEmpty())
        assertEquals(1, host.playEngines.size)

        host.stopPlay()
        assertFalse(host.isPlaying)
        assertTrue(ledger.owners.none { it.contains("(Play") }, "${ledger.owners}")
    }

    @Test
    fun JoinPlay_WithoutPlay_StartsOne() {
        writePingModule()
        loaded(emptyList())
        val engine = Engine()

        host.joinPlay(engine)

        assertEquals(listOf(engine), host.playEngines)
        assertEquals(listOf<Any>(engine), ping(engine))
    }

    @Test
    fun ReloadInPlay_InstallsTheNewModuleOnEveryEngine() {
        writePingModule()
        loaded(emptyList())
        val engines = listOf(Engine(), Engine(), Engine())
        host.startPlay(engines[0])
        engines.drop(1).forEach(host::joinPlay)
        val oldLoader = host.classLoader!!

        write("Code/Spinner.kt", SPINNER_V2)
        loaded(emptyList())

        engines.forEach { engine ->
            val systems = engine.systemManager.systems.filter { it.javaClass.name == "game.SpinnerSystem" }
            assertEquals(1, systems.size)
            assertNotSame(oldLoader, systems.single().javaClass.classLoader)
            assertEquals(listOf<Any>(engine), ping(engine))
        }
    }
}
