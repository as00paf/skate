package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionKind
import com.pafoid.skate.engine.input.BindingCodes
import com.pafoid.skate.engine.input.FakeInputBackend
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.scripting.api.NoScriptControls
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptBinding
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptControls
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.ScriptControlServices
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.ActionPlaceholders
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.ReaderUiInputSource
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScriptControlsTest {
    @TempDir
    lateinit var dir: File

    private class KotlinHost(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("kts")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    private class Holder : Script {
        var controls: ScriptControls = NoScriptControls
        override fun onCreate(ctx: ScriptContext) { controls = ctx.controls }
    }

    private class GameRun(settings: File, host: ScriptHost, extension: String, source: String = "") {
        val logger = LoggerService()
        val backend = FakeInputBackend()
        val pad = FakeInputBackend.Pad()
        val scene = Scene("Level1")
        private val provider = InputProvider(logger, backend).also { it.attach() }
        private val events = EventSystem()
        val input = InputSystem(provider, events, readText = { PROJECT.toJson() })
        private val store = GameSettingsStore(settings, logger)
        val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(
                controls = ScriptControlServices(input.actionMap, input.playerBindings, input.bindingListener) { null },
            ),
            compileExecutor = Executor(Runnable::run),
            readBytes = { source.toByteArray() },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val ui = ReaderUiInputSource(input.reader)
        private val texts = ActionPlaceholders({ input.actionMap }, { input.schemes.active }, { null })
        var uiFrame = ui.frame(0f)

        init {
            input.playerBindingStore = { store }
            input.mappings = InputMappings(actionsPath = "input.actions.json")
            scene.addChild(
                GameObject("Menu").addComponent(Transform()).addComponent(ScriptComponent("Menu.$extension")),
            )
            input.init(scene)
            scripting.init(scene)
            backend.plug(0, pad)
            scene.isRunning = true
            frame()
        }

        fun frame() {
            input.update(DT)
            uiFrame = ui.frame(DT)
            scripting.update(DT)
            provider.endFrame()
        }

        fun key(key: Int, down: Boolean) =
            keys().keyCallback(0L, key, 0, if (down) KeyAction.PRESS else KeyAction.RELEASE, 0)

        fun text(id: String) = texts.expand("{action:$id}")

        private fun keys() = assertNotNull(backend.keys)
    }

    private val settings get() = File(dir, "game.settings.json")

    private fun play(script: Script) = GameRun(settings, KotlinHost(script), "kts")

    @Test
    fun Script_RebindsKeyboardAndGamepad_AndTheNextRunStartsWithThem() {
        val first = Holder()
        val run = play(first)
        assertEquals("Space", run.text("jump"))

        assertTrue(first.controls.rebind("jump", "key.f"))
        assertTrue(first.controls.rebind("jump", "pad.y"))
        assertEquals("F", run.text("jump"), "the text shows the new key at once")

        val second = Holder()
        val next = play(second)
        assertEquals(listOf("key.f", "pad.y"), second.controls.action("jump")?.bindings?.map(ScriptBinding::code))
        assertEquals(true, second.controls.action("jump")?.changed)
        next.input.reader.wasActionPressed("jump")
        next.key(KEY_F, true)
        next.frame()
        assertTrue(next.input.reader.isActionDown("jump"))
        next.key(KEY_F, false)
        next.pad.buttons[GamepadConstants.BUTTON_Y] = true
        next.frame()
        assertTrue(next.input.reader.isActionDown("jump"))
        assertEquals("Y", next.text("jump"))
        assertTrue(next.input.actionMap.toProfile().overrides.isEmpty(), "the project's bindings are untouched")

        assertTrue(second.controls.reset("jump"))
        assertEquals("A", next.text("jump"))
        assertFalse("jump" in settings.readText())
    }

    @Test
    fun Script_Listening_ThePressNeitherActsNorClosesTheMenu() {
        val menu = Holder()
        val run = play(menu)
        val heard = ArrayList<String?>()
        run.input.reader.wasActionPressed("fire")

        menu.controls.listen { heard += it?.code }
        run.key(Keys.E, true)
        run.frame()
        assertEquals(listOf<String?>("key.e"), heard)
        assertFalse(run.input.reader.isActionDown("fire") || run.input.reader.wasActionPressed("fire"))
        menu.controls.rebind("jump", "key.e", "swap")
        run.frame()
        assertFalse(run.input.reader.isActionDown("jump"), "still the press that chose it")
        run.key(Keys.E, false)
        run.frame()
        run.key(Keys.E, true)
        run.frame()
        assertTrue(run.input.reader.isActionDown("jump"))
        run.key(Keys.E, false)
        run.frame()

        menu.controls.listen { heard += it?.code }
        run.key(Keys.ESCAPE, true)
        run.frame()
        assertEquals(listOf("key.e", null), heard)
        assertFalse(run.uiFrame.pause || run.uiFrame.cancel, "Escape only cancelled the wait")
        run.key(Keys.ESCAPE, false)
        run.frame()
        run.key(Keys.ESCAPE, true)
        run.frame()
        assertTrue(run.uiFrame.pause && run.uiFrame.cancel, "the next Escape is the menu's again")
    }

    @Test
    fun Script_Listening_AnswersWhileTheGameIsPaused_AndEndsWithTheScript() {
        val menu = Holder()
        val run = play(menu)
        val heard = ArrayList<String?>()
        run.scene.isPaused = true
        menu.controls.listen("gamepad") { heard += it?.code }
        run.pad.axes[GamepadConstants.AXIS_RIGHT_TRIGGER] = 1f
        run.frame()
        assertEquals(listOf<String?>("axis.rt"), heard)

        run.scene.isPaused = false
        menu.controls.listen { heard += it?.code }
        assertTrue(menu.controls.listening)
        run.scene.isRunning = false
        run.frame()
        assertFalse(run.input.bindingListener.isListening)
        assertEquals(1, heard.size, "a script that is gone hears nothing")
    }

    @Test
    fun Script_ConflictsAndBadArguments_ChangeNothing() {
        val menu = Holder()
        val run = play(menu)
        val controls = menu.controls
        assertEquals(listOf("fire"), controls.conflicts("jump", "key.e"))
        assertFalse(controls.rebind("jump", "key.e"))
        assertFalse(controls.rebind("nope", "key.f"))
        assertFalse(controls.rebind("jump", "nope"))
        assertFalse(controls.rebind("jump", "key.f", "nope"))
        assertFalse(controls.rebind("jump", "key.f", slot = 9))
        assertFalse(controls.reset("nope"))
        assertFalse(controls.listen("wheel") {})
        assertNull(controls.action("nope"))
        assertEquals("Space", run.text("jump"))
        assertFalse(settings.isFile)

        assertTrue(controls.rebind("jump", "key.e", "share"))
        assertEquals("Jump", controls.actions.single { it.id == "jump" }.name)
        assertTrue(controls.actions.single { it.id == "jump" }.project)
    }

    @Test
    fun Script_AddsAndRemovesBindings_AndTheNextRunStartsWithThem() {
        val first = Holder()
        play(first)
        assertTrue(first.controls.add("steer", "key.j", scale = -1f))
        assertTrue(first.controls.remove("steer", 0))
        assertTrue(first.controls.remove("fire", 0), "an action can end up without any")
        assertFalse(first.controls.add("steer", "key.j", "share"), "it has J already")
        assertFalse(first.controls.add("steer", "axis.left_x.neg", "share"), "the whole stick is bound")
        assertFalse(first.controls.add("steer", "key.space"), "used by jump")
        assertFalse(first.controls.add("steer", "key.k", scale = 0f))
        assertFalse(first.controls.remove("steer", 3))
        assertFalse(first.controls.remove("nope", 0))

        val second = Holder()
        val next = play(second)
        val steer = assertNotNull(second.controls.action("steer")).bindings
        assertEquals(listOf("key.a" to -1f, "axis.left_x.pos" to 1f, "key.j" to -1f), steer.map { it.code to it.scale })
        assertEquals("Left X", steer[1].name)
        assertEquals(emptyList(), second.controls.action("fire")?.bindings)
        next.key(KEY_J, true)
        next.frame()
        assertEquals(-1f, next.input.reader.actionValue("steer"))
    }

    @Test
    fun Lua_AddsAndRemovesBindings_AndReadsARefusal() {
        val script = """
            function onCreate(ctx)
              local c = ctx.controls
              if c.add("steer", "key.j", "reject", -1) and c.add("steer", "key.k") and c.remove("steer", 0)
                and not c.rebind("steer", "key.a", "share", 1) then c.add("steer", "key.l") end
            end
        """.trimIndent()
        val run = GameRun(settings, LuaScriptHost(), "lua", script)
        val codes = run.input.actionMap.bindings("steer").map(BindingCodes::of)
        assertEquals(listOf("key.a", "axis.left_x.pos", "key.j", "key.k", "key.l"), codes)
    }

    private companion object {
        const val DT = 1f / 60f
        const val KEY_F = 70
        const val KEY_J = 74
        val PROJECT = ProjectActionSet(
            actions = listOf(
                ProjectAction(
                    "jump", "Jump",
                    defaults = listOf(
                        ActionBinding.Key(Keys.SPACE), ActionBinding.GamepadButton(GamepadConstants.BUTTON_A),
                    ),
                ),
                ProjectAction("fire", "Fire", defaults = listOf(ActionBinding.Key(Keys.E))),
                ProjectAction(
                    "steer", "Steer", kind = ActionKind.AXIS,
                    defaults = listOf(
                        ActionBinding.Key(Keys.D), ActionBinding.Key(Keys.A, -1f),
                        ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_X),
                    ),
                ),
            ),
        )
    }
}
