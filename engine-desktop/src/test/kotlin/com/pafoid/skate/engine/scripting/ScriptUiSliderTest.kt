package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UISliderComponent
import com.pafoid.skate.engine.ui.UiSliderChanged
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

class ScriptUiSliderTest {

    private fun play(extension: String, source: String, host: ScriptHost) {
        val path = "Assets/Scripts/Menu.$extension"
        val events = EventSystem()
        val logger = LoggerService()
        val errors = ArrayList<ScriptErrorEvent>()
        events.subscribe<ScriptErrorEvent> { errors += it }
        val scripting = ScriptingSystem(
            logger, events,
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val element = UIElementComponent()
        val slider = UISliderComponent(0f, 1f, 0.5f, 0.25f)
        val volume = GameObject("Volume").addComponent(element).addComponent(slider)
        val scene = Scene("name")
        scene.addChild(volume)
        scene.addChild(GameObject("Menu").addComponent(Transform()).addComponent(ScriptComponent(path)))
        scripting.init(scene)
        scene.isRunning = true
        scripting.update(1f / 60f)

        assertEquals(emptyList(), errors.map { it.error })
        assertEquals(listOf(10f, 20f, 13f, 1.5f), listOf(slider.min, slider.max, slider.value, slider.step))
        assertEquals(false, element.interactable)

        events.publish(UiSliderChanged(volume, 14.5f))
        scripting.update(1f / 60f)
        assertEquals(emptyList(), errors.map { it.error })
        assertEquals(listOf("start true", "moved Volume true"), logger.logs.map { it.message.substringAfter("] ") })
    }

    @Test
    fun KotlinScript_SetsTheSlider_AndHearsThePlayerMoveIt() = play("kts", KOTLIN, KotlinScriptHost())

    @Test
    fun LuaScript_SetsTheSlider_AndHearsThePlayerMoveIt() = play("lua", LUA, LuaScriptHost())

    @Test
    fun TypeScript_SetsTheSlider_AndHearsThePlayerMoveIt() = play("ts", TYPESCRIPT, TypeScriptHost())
}

private val KOTLIN = """
    onCreate { ctx ->
        val s = ctx.scene.find("Volume")?.getComponent(ScriptUiSlider::class) ?: return@onCreate
        val start = s.min == 0f && s.max == 1f && s.value == 0.5f && s.step == 0.25f && s.enabled
        val ranges = s.setRange(10f, 20f) && s.value == 10f && !s.setRange(5f, 1f)
        s.step = 1.5f
        s.value = 12.6f
        s.value = Float.NaN
        s.enabled = false
        ctx.log.info("start ${'$'}{start && ranges}")
        ctx.events.on(ScriptUiEvents.VALUE_CHANGED) { e ->
            val change = e as ScriptUiSliderChange
            ctx.log.info("moved ${'$'}{change.entity.name} ${'$'}{change.value == 14.5f}")
        }
    }
""".trimIndent()

private val LUA = """
    function onCreate(ctx)
      local s = ctx.scene.find("Volume").getComponent("UiSlider")
      local start = s.min == 0 and s.max == 1 and s.value == 0.5 and s.step == 0.25 and s.enabled
      local ranges = s.setRange(10, 20) and s.value == 10 and not s.setRange(5, 1)
      s.step = 1.5
      s.value = 12.6
      s.value = 0 / 0
      s.enabled = false
      ctx.log.info("start " .. tostring(start and ranges))
      ctx.events.on("ui.value_changed", function(e)
        ctx.log.info("moved " .. e.entity.name .. " " .. tostring(e.value == 14.5))
      end)
    end
""".trimIndent()

private val TYPESCRIPT = """
    export function onCreate(ctx: any) {
      const s = ctx.scene.find("Volume").getComponent("UiSlider");
      const start = s.min === 0 && s.max === 1 && s.value === 0.5 && s.step === 0.25 && s.enabled;
      const ranges = s.setRange(10, 20) && s.value === 10 && !s.setRange(5, 1);
      s.step = 1.5;
      s.value = 12.6;
      s.value = NaN;
      s.enabled = false;
      ctx.log.info("start " + (start && ranges));
      ctx.events.on("ui.value_changed", (e: any) => ctx.log.info("moved " + e.entity.name + " " + (e.value === 14.5)));
    }
""".trimIndent()
