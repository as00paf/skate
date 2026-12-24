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
import com.pafoid.skate.engine.ui.UiHoverChanged
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

class ScriptUiHoverTest {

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
        val button = GameObject("Play").addComponent(Transform())
        val scene = Scene("name")
        scene.addChild(button)
        scene.addChild(GameObject("Menu").addComponent(Transform()).addComponent(ScriptComponent(path)))
        scripting.init(scene)
        scene.isRunning = true
        scripting.update(1f / 60f)
        events.publish(UiHoverChanged(null, button))
        events.publish(UiHoverChanged(button, null))
        scripting.update(1f / 60f)

        assertEquals(emptyList(), errors.map { it.error })
        assertEquals(listOf("hover none Play", "hover Play none"), logger.logs.map { it.message.substringAfter("] ") })
    }

    @Test
    fun KotlinScript_HearsThePointerComeAndGo() = play("kts", KOTLIN, KotlinScriptHost())

    @Test
    fun LuaScript_HearsThePointerComeAndGo() = play("lua", LUA, LuaScriptHost())

    @Test
    fun TypeScript_HearsThePointerComeAndGo() = play("ts", TYPESCRIPT, TypeScriptHost())
}

private val KOTLIN = """
    onCreate { ctx ->
        ctx.events.on(ScriptUiEvents.HOVER_CHANGED) { e ->
            val h = e as ScriptUiFocusChange
            ctx.log.info("hover ${'$'}{h.from?.name ?: "none"} ${'$'}{h.to?.name ?: "none"}")
        }
    }
""".trimIndent()

private val LUA = """
    function onCreate(ctx)
      ctx.events.on("ui.hover_changed", function(e)
        ctx.log.info("hover " .. (e.from and e.from.name or "none") .. " " .. (e.to and e.to.name or "none"))
      end)
    end
""".trimIndent()

private val TYPESCRIPT = """
    export function onCreate(ctx) {
      ctx.events.on("ui.hover_changed", (e) => ctx.log.info("hover " + (e.from?.name ?? "none") + " " + (e.to?.name ?? "none")));
    }
""".trimIndent()
