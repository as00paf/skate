package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.GameComponents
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
        val guarded = engine.systemManager.systems.filterIsInstance<GuardedSystem>().single()

        engine.systemManager.update(1f / 60f)
        engine.systemManager.update(1f / 60f)

        assertTrue(guarded.failed)
        assertFalse(guarded.enabled)
        val error = errors.single()
        assertEquals("Code/Game.kt", error.path)
        assertEquals(13, error.line)
        assertTrue(error.message.contains("boom"), error.message)
    }

    @Test
    fun StopPlay_RemovesAndDestroysModuleSystems() {
        writeModule()
        loaded(emptyList())
        val engine = Engine()
        host.startPlay(engine)
        val guarded = engine.systemManager.systems.filterIsInstance<GuardedSystem>().single()

        host.stopPlay()

        assertTrue(engine.systemManager.systems.none { it is GuardedSystem })
        assertEquals(true, guarded.inner.javaClass.getMethod("getDestroyed").invoke(guarded.inner))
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
        val systems = engine.systemManager.systems.map { (it as? GuardedSystem)?.inner ?: it }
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
}
