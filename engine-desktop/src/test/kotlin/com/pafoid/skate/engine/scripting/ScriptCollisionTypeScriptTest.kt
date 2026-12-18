package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.events.CollisionEnded
import com.pafoid.skate.engine.events.TriggerEntered
import com.pafoid.skate.engine.events.TriggerExited
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals

/** The TypeScript host (desktop only) hears collisions and triggers, as the Kotlin and Lua tests do. */
class ScriptCollisionTypeScriptTest {

    @Test
    fun TypeScript_ReactsToTheOtherEntityAndImpulse() {
        val scene = Scene()
        val snowball = GameObject("Snowball").addComponent(Transform()).also { scene.addChild(it) }
        val wall = GameObject("Wall").addComponent(Transform()).also { scene.addChild(it) }
        val gate = GameObject("Gate").addComponent(Transform()).also { scene.addChild(it) }
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()
        val source = """
            export function onCreate(ctx: any) {
              ctx.events.on("physics.collision", (c: any) => ctx.log.info("event " + c.self.name + " hit " + c.other.name));
              ctx.events.on("physics.trigger_entered", (c: any) => ctx.log.info("trigger " + c.self.name + " " + c.other.name));
            }
            export function onCollisionEnter(ctx: any, hit: any) {
              ctx.log.info("hit " + hit.other.name + " " + hit.impulse + " " + (hit.normal.y > 0 ? "up" : "down"));
            }
            export function onCollisionExit(ctx: any, other: any) { ctx.log.info("left " + other.name); }
            export function onTriggerEnter(ctx: any, other: any) { ctx.log.info("gate " + other.name); }
            export function onTriggerExit(ctx: any, other: any) { ctx.log.info("passed " + other.name); }
        """.trimIndent()
        val host = TypeScriptHost()
        try {
            val rt = ScriptRuntime(
                ScriptHostRegistry().apply { register(host) },
                sceneRoot = { scene },
                onError = { errors += it },
                logSink = { _, m -> logs += m.substringAfter("] ") },
                readSource = { source },
            )
            val components = listOf(ScriptComponent("snowball.ts").also { snowball.addComponent(it) })
            rt.update(components, 0.1f)
            rt.post(Collision(snowball, wall, Vector3f(), Vector3f(0f, 1f, 0f), 42.5f))
            rt.post(CollisionEnded(snowball, wall))
            rt.post(TriggerEntered(gate, snowball))
            rt.post(TriggerExited(gate, snowball))
            rt.update(components, 0.1f)
        } finally {
            host.close()
        }

        assertEquals(emptyList(), errors)
        assertEquals(
            listOf(
                "event Snowball hit Wall", "trigger Gate Snowball",
                "hit Wall 42.5 up", "left Wall", "gate Gate", "passed Gate",
            ),
            logs,
        )
    }
}
