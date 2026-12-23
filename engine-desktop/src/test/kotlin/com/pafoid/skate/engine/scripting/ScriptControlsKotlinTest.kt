package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.BindingListener
import com.pafoid.skate.engine.input.FakeRawInput
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.PlayerBindings
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ReaderScriptInput
import com.pafoid.skate.engine.scripting.runtime.ScriptControlServices
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

class ScriptControlsKotlinTest {
    private val raw = FakeRawInput()
    private val map = ActionMap()
        .define(action("marble.jump", ActionBinding.Key(Keys.SPACE), PAD_A))
        .define(action("marble.restart", ActionBinding.Key(Keys.R)))
    private val listener = BindingListener(raw)
    private val reader = ActionInputReader(listener.gate(raw), map)
    private val logs = ArrayList<String>()
    private val errors = ArrayList<ScriptError>()
    private val component = ScriptComponent("Rebinder.kts")
    private val runtime = ScriptRuntime(
        ScriptHostRegistry().apply { register(KotlinScriptHost()) },
        services = ScriptServices(
            input = ReaderScriptInput(reader),
            controls = ScriptControlServices(map, PlayerBindings(map) { null }, listener) { null },
        ),
        sceneRoot = { Scene() },
        onError = { errors += it },
        logSink = { _, m -> logs += m.substringAfter("] ") },
        compileExecutor = Executor(Runnable::run),
        readSource = { SOURCE },
    )

    private fun action(id: String, vararg defaults: ActionBinding) =
        ActionDefinition(id, InputContext.GAMEPLAY, "Test", defaults = defaults.toList())

    private fun frame() {
        listener.update(DT)
        reader.update()
        runtime.update(listOf(component), DT)
    }

    private fun tap(press: () -> Unit) {
        press()
        frame()
        raw.releaseAll()
        frame()
    }

    @Test
    fun KotlinScript_OfTheTestGuide_RebindsSwapsCancelsAndResets() {
        GameObject("Rebinder").apply { addComponent(Transform()); addComponent(component) }
        frame()
        fun rebind(press: () -> Unit): String {
            tap { raw.keys += K }
            tap(press)
            return logs.last()
        }

        assertEquals(listOf("jump: Space, A"), logs)
        assertEquals("jump: F, A", rebind { raw.keys += F })
        assertEquals("jump: R, A", rebind { raw.keys += Keys.R })
        assertEquals(listOf<ActionBinding>(ActionBinding.Key(F)), map.bindings("marble.restart"))
        assertEquals("jump: R, A", rebind { raw.keys += Keys.ESCAPE })
        assertEquals("jump: R, X", rebind { raw.buttons += GamepadConstants.BUTTON_X })
        tap { raw.keys += L }
        assertEquals("jump: Space, A", logs.last())
        assertEquals(emptyList(), errors)
        runtime.stop()
    }

    private companion object {
        const val DT = 1f / 60f
        val PAD_A = ActionBinding.GamepadButton(GamepadConstants.BUTTON_A)
        const val F = 70
        const val K = 75
        const val L = 76
        val SOURCE = """
            fun show(ctx: ScriptContext) =
                ctx.log.info("jump: " + ctx.controls.action("marble.jump")?.bindings?.joinToString { it.name })
            onCreate { ctx -> show(ctx) }
            onUpdate { ctx, _ ->
                if (ctx.input.isKeyPressed(75) && !ctx.controls.listening) {
                    ctx.log.info("press a key or a button")
                    ctx.controls.listen { pressed ->
                        if (pressed != null) ctx.controls.rebind("marble.jump", pressed.code, "swap")
                        show(ctx)
                    }
                }
                if (ctx.input.isKeyPressed(76)) {
                    ctx.controls.resetAll()
                    show(ctx)
                }
            }
        """.trimIndent()
    }
}
