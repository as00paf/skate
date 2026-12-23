package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextInputComponent
import com.pafoid.skate.engine.ui.UiDirection
import com.pafoid.skate.engine.ui.UiInputFrame
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiScaleMode
import com.pafoid.skate.engine.ui.UiScreenSize
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A script sets a text input's default, the player edits it with the keyboard, then with the gamepad's on-screen
 * keyboard, and each submit reaches the script as `ui.text_submitted` with the typed text, in every host.
 */
class ScriptUiTextInputTest {

    private fun play(path: String, source: String, host: ScriptHost) {
        val events = EventSystem()
        val logger = LoggerService()
        val scene = Scene("name")
        val errors = ArrayList<ScriptErrorEvent>()
        events.subscribe<ScriptErrorEvent> { errors += it }
        val scripting = ScriptingSystem(
            logger, events,
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val canvas = GameObject("Canvas").addComponent(Transform())
            .addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL))
        val input = GameObject("NameInput").addComponent(Transform())
            .addComponent(UIElementComponent().placed(0f, 0f, 100f, 100f, 400f, 64f))
            .addComponent(UITextInputComponent(maxLength = 8))
        canvas.addChild(input)
        scene.addChild(canvas)
        scene.addChild(GameObject("Director").addComponent(Transform()).addComponent(ScriptComponent(path)))
        scripting.init(scene)
        scene.isRunning = true

        val screen = UiScreenSize(1000, 800)
        val ui = UiInputSystem { UiInputFrame() }.also { it.events = events }
        fun ui(f: UiInputFrame) {
            UiLayoutSystem(screen = { screen }).layoutCanvas(canvas, screen)
            ui.process(listOf(canvas), f)
        }

        scripting.update(1f / 60f) // onCreate sets the default "Ann"
        assertEquals("Ann", input.requireComponent<UITextInputComponent>().text)

        ui(UiInputFrame(next = true))
        ui(UiInputFrame().withText(erase = true))
        ui(UiInputFrame().withText(typed = "dy"))
        ui(UiInputFrame(confirm = true)) // Enter submits "Andy"
        scripting.update(1f / 60f) // events reach the scripts at their next update
        ui(UiInputFrame(confirm = true).withText(gamepad = true)) // opens the on-screen keyboard on "A"
        ui(UiInputFrame(navigate = setOf(UiDirection.RIGHT)).withText(gamepad = true))
        ui(UiInputFrame(confirm = true).withText(gamepad = true)) // types "B"
        ui(UiInputFrame(pause = true).withText(gamepad = true)) // Start submits "AndyB"
        scripting.update(1f / 60f)

        assertEquals(emptyList(), errors.map { it.error })
        assertEquals(
            listOf("default Ann 8 false", "submit NameInput Andy Andy", "submit NameInput AndyB AndyB"),
            logger.logs.map { it.message.substringAfter("] ") },
        )
    }

    @Test
    fun KotlinScript_SetsTheDefault_AndReadsEachSubmit() =
        play("Assets/Scripts/Director.kts", KOTLIN, KotlinScriptHost())

    @Test
    fun LuaScript_SetsTheDefault_AndReadsEachSubmit() = play("Assets/Scripts/Director.lua", LUA, LuaScriptHost())

    @Test
    fun TypeScript_SetsTheDefault_AndReadsEachSubmit() {
        val host = TypeScriptHost()
        try {
            play("Assets/Scripts/Director.ts", TYPESCRIPT, host)
        } finally {
            host.close()
        }
    }
}

private val KOTLIN = """
    onCreate { ctx ->
        val field = ctx.scene.find("NameInput")!!.getComponent<ScriptUiTextInput>()!!
        field.text = "Ann"
        ctx.log.info("default ${'$'}{field.text} ${'$'}{field.maxLength} ${'$'}{field.keyboardOpen}")
        ctx.events.on(ScriptUiEvents.TEXT_SUBMITTED) { e ->
            val s = e as ScriptUiTextSubmit
            ctx.log.info("submit ${'$'}{s.entity.name} ${'$'}{s.text} ${'$'}{field.text}")
        }
    }
""".trimIndent()

private val LUA = """
    function onCreate(ctx)
      local field = ctx.scene.find("NameInput").getComponent("UiTextInput")
      field.text = "Ann"
      ctx.log.info("default " .. field.text .. " " .. field.maxLength .. " " .. tostring(field.keyboardOpen))
      ctx.events.on("ui.text_submitted", function(e) ctx.log.info("submit " .. e.entity.name .. " " .. e.text .. " " .. field.text) end)
    end
""".trimIndent()

private val TYPESCRIPT = """
    export function onCreate(ctx: any) {
      const field = ctx.scene.find("NameInput").getComponent("UiTextInput");
      field.text = "Ann";
      ctx.log.info(["default", field.text, field.maxLength, field.keyboardOpen].join(" "));
      ctx.events.on("ui.text_submitted", (e: any) => ctx.log.info(["submit", e.entity.name, e.text, field.text].join(" ")));
    }
""".trimIndent()
