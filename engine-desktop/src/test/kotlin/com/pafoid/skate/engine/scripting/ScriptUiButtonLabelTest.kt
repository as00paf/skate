package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.core.StringSource
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.render.ui.UiFont
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiRenderSystem
import com.pafoid.skate.engine.ui.UiScaleMode
import com.pafoid.skate.engine.ui.UiScreenSize
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A script reads a button's label, then sets its key and `labelArgs = ["@items.sword"]`; the drawn label shows the
 * arg's localized text, in English and in French, in every host.
 */
class ScriptUiButtonLabelTest {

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
        val button = GameObject("EquipButton").addComponent(Transform())
            .addComponent(UIElementComponent().placed(0f, 0f, 100f, 100f, 400f, 64f))
            .addComponent(UIButtonComponent(labelKey = "hud.plain"))
        canvas.addChild(button)
        scene.addChild(canvas)
        scene.addChild(GameObject("Director").addComponent(Transform()).addComponent(ScriptComponent(path)))
        scripting.init(scene)
        scene.isRunning = true

        val drawn = mutableListOf<String>()
        val font = object : UiFont {
            override fun measure(text: String, size: Float) = text.length * size * 0.5f
            override fun draw(
                list: UiDrawList, text: String, x: Float, y: Float, size: Float, r: Float, g: Float, b: Float, a: Float,
            ): Float {
                drawn += text
                return 0f
            }
        }
        val strings = strings()
        val render = UiRenderSystem({ null }, strings, { font }, { null })
        fun draw(): List<String> {
            drawn.clear()
            UiLayoutSystem(screen = { SCREEN }).layoutCanvas(canvas, SCREEN)
            render.draw(UiDrawList(), listOf(canvas))
            return drawn.toList()
        }

        assertEquals(listOf("Plain"), draw())
        scripting.update(1f / 60f) // onCreate sets the label

        assertEquals(emptyList(), errors.map { it.error })
        assertEquals(listOf("before hud.plain 0"), logger.logs.map { it.message.substringAfter("] ") })
        val component = button.requireComponent<UIButtonComponent>()
        assertEquals("hud.picked", component.labelKey)
        assertEquals(listOf("@items.sword"), component.labelArgs)
        assertEquals(listOf("Picked up Sword"), draw())
        strings.setLocale("fr")
        assertEquals(listOf("Ramassé : Épée"), draw())
    }

    private fun strings() = StringManager(quietLogger(), logSource = "game").apply {
        addStrings(
            StringSource.memory(
                "game",
                mapOf(
                    "hud.properties" to "hud.picked=Picked up %s\nitems.sword=Sword\nhud.plain=Plain\n",
                    "hud_fr.properties" to "hud.picked=Ramassé : %s\nitems.sword=Épée\nhud.plain=Simple\n",
                ).mapValues { it.value.toByteArray(Charsets.UTF_8) },
            ),
        )
        setLocale("en")
    }

    @Test
    fun KotlinScript_SetsLabelArgs_AndTheLabelShowsTheLocalizedArg() =
        play("Assets/Scripts/Director.kts", KOTLIN, KotlinScriptHost())

    @Test
    fun LuaScript_SetsLabelArgs_AndTheLabelShowsTheLocalizedArg() =
        play("Assets/Scripts/Director.lua", LUA, LuaScriptHost())

    @Test
    fun TypeScript_SetsLabelArgs_AndTheLabelShowsTheLocalizedArg() {
        val host = TypeScriptHost()
        try {
            play("Assets/Scripts/Director.ts", TYPESCRIPT, host)
        } finally {
            host.close()
        }
    }

    private fun quietLogger() = LoggerService().apply { consoleSink = { _, _ -> } }

    private companion object {
        val SCREEN = UiScreenSize(1280, 720)
    }
}

private val KOTLIN = """
    onCreate { ctx ->
        val button = ctx.scene.find("EquipButton")!!.getComponent<ScriptUiButton>()!!
        ctx.log.info("before ${'$'}{button.labelKey} ${'$'}{button.labelArgs.size}")
        button.labelKey = "hud.picked"
        button.labelArgs = listOf("@items.sword")
    }
""".trimIndent()

private val LUA = """
    function onCreate(ctx)
      local button = ctx.scene.find("EquipButton").getComponent("UiButton")
      ctx.log.info("before " .. button.labelKey .. " " .. #button.labelArgs)
      button.labelKey = "hud.picked"
      button.labelArgs = { "@items.sword" }
    end
""".trimIndent()

private val TYPESCRIPT = """
    export function onCreate(ctx: any) {
      const button = ctx.scene.find("EquipButton").getComponent("UiButton");
      ctx.log.info(["before", button.labelKey, button.labelArgs.length].join(" "));
      button.labelKey = "hud.picked";
      button.labelArgs = ["@items.sword"];
    }
""".trimIndent()
