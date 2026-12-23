package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.BindingListener
import com.pafoid.skate.engine.input.FakeRawInput
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.PlayerBindings
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptControlServices
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

class ScriptControlsTypeScriptTest {
    private val raw = FakeRawInput()
    private val map = ActionMap()
        .define(action("jump", ActionBinding.Key(Keys.SPACE)))
        .define(action("fire", ActionBinding.Key(Keys.E)))
    private val listener = BindingListener(raw)
    private val controls = ScriptControlServices(map, PlayerBindings(map) { null }, listener) { null }

    private fun action(id: String, vararg defaults: ActionBinding) =
        ActionDefinition(id, InputContext.GAMEPLAY, "Test", defaults = defaults.toList())

    @Test
    fun TypeScript_ListsListensAndRebinds() {
        val logs = ArrayList<String>()
        val errors = ArrayList<ScriptError>()
        val component = ScriptComponent("Menu.ts")
        GameObject("Menu").apply { addComponent(Transform()); addComponent(component) }
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(TypeScriptHost()) },
            services = ScriptServices(controls = controls),
            sceneRoot = { Scene() },
            onError = { errors += it },
            logSink = { _, m -> logs += m.substringAfter("] ") },
            compileExecutor = Executor(Runnable::run),
            readSource = { SOURCE },
        )
        runtime.update(listOf(component), DT)
        raw.buttons += GamepadConstants.BUTTON_X
        listener.update(DT)
        runtime.update(listOf(component), DT)
        runtime.stop()

        assertEquals(emptyList(), errors)
        assertEquals(
            listOf("jump,fire", "taken by fire, true false", "listening true", "got pad.x, jump: Space|X", "null, 1"),
            logs,
        )
    }

    private companion object {
        const val DT = 1f / 60f
        val SOURCE = """
            export function onCreate(ctx: any) {
              const c = ctx.controls;
              ctx.log.info(c.actions.map((a: any) => a.id).join(","));
              ctx.log.info("taken by " + c.conflicts("jump", "key.e") + ", " + c.listen("gamepad", (b: any) => {
                c.rebind("jump", b.code);
                ctx.log.info("got " + b.code + ", jump: " + c.action("jump").bindings.map((x: any) => x.name).join("|"));
                c.reset("jump");
                c.listen((again: any) => {
                  ctx.log.info(again + ", " + c.action("jump").bindings.length);
                });
                c.cancel();
              }) + " " + c.rebind("jump", "key.e"));
              ctx.log.info("listening " + c.listening);
            }
        """.trimIndent()
    }
}
