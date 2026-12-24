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
    @Test
    fun TypeScript_AddsAndRemovesBindings() {
        val steer = listOf(ActionBinding.Key(Keys.D), ActionBinding.Key(Keys.A, -1f))
        val map = ActionMap().define(ActionDefinition("steer", InputContext.GAMEPLAY, "Test", defaults = steer))
        val errors = ArrayList<ScriptError>()
        val component = ScriptComponent("Menu.ts")
        GameObject("Menu").apply { addComponent(Transform()); addComponent(component) }
        val listener = BindingListener(FakeRawInput())
        val controls = ScriptControlServices(map, PlayerBindings(map) { null }, listener) { null }
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(TypeScriptHost()) },
            services = ScriptServices(controls = controls),
            sceneRoot = { Scene() },
            onError = { errors += it },
            compileExecutor = Executor(Runnable::run),
            readSource = { SOURCE },
        )
        runtime.update(listOf(component), 1f / 60f)
        runtime.stop()

        assertEquals(emptyList(), errors)
        assertEquals(
            listOf<ActionBinding>(steer[1], ActionBinding.Key(74, -1f), ActionBinding.Key(75)), map.bindings("steer"),
        )
    }

    private companion object {
        val SOURCE = """
            export function onCreate(ctx: any) {
              const c = ctx.controls;
              if (c.add("steer", "key.j", "reject", -1) && c.remove("steer", 0) && !c.remove("steer", 5)) {
                c.add("steer", "key.k");
              }
            }
        """.trimIndent()
    }
}
