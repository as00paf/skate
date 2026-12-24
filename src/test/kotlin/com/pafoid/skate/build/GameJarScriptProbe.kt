package com.pafoid.skate.build

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime

object GameJarScriptProbe {
    const val EXPECTED = "log: [probe.ts] skate on lane 7"

    private val SCRIPT = """
        interface Ctx { entity: any; log: any }
        export function onUpdate(ctx: Ctx, dt: number): void {
            const lane: string = /lane-(\d+)/.exec(ctx.entity.name)![1];
            ctx.log.info("skate on lane " + lane);
        }
    """.trimIndent()

    @JvmStatic
    fun main(args: Array<String>) {
        val component = ScriptComponent("probe.ts", mutableMapOf())
        GameObject("lane-7").addComponent(Transform()).addComponent(component)
        val hosts = ScriptHostRegistry().apply { registerDiscovered { println("host: $it") } }
        ScriptRuntime(
            hosts,
            sceneRoot = { Scene() },
            onError = { println("error: $it") },
            logSink = { _, message -> println("log: $message") },
            readSource = { SCRIPT },
        ).update(listOf(component), 0.1f)
        hosts.closeAll()
    }
}
