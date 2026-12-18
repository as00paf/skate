package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.scripting.runtime.ScriptSpawner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** In TypeScript (desktop only): gravityScale and useCCD on a spawned body, an entity's children. */
class ScriptBodyTuningTypeScriptTest {

    @Test
    fun TypeScript_TunesASpawnedBody_AndListsChildren() {
        val scene = Scene()
        val truck = GameObject("Truck").addComponent(Transform()).also { scene.addChild(it) }
        listOf("Cab", "Wheel", "Bed").forEach { truck.addChild(GameObject(it).addComponent(Transform())) }
        val thrower = GameObject("Thrower").addComponent(Transform()).also { scene.addChild(it) }
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()
        val source = """
            export function onCreate(ctx: any) {
              const ball = ctx.scene.spawnPrimitive("sphere", { x: 0, y: 2, z: 0 }, null, "dynamic");
              const body = ball.getComponent("RigidBody");
              body.gravityScale = 0.5;
              body.useCCD = true;
              ctx.log.info("body " + body.gravityScale + " " + body.useCCD);
              const parts = ctx.scene.find("Truck").children;
              const names: string[] = [];
              for (let i = 0; i < parts.length; i++) names.push(parts[i].name);
              ctx.log.info("parts " + parts.length + " " + names.join(","));
            }
        """.trimIndent()
        val host = TypeScriptHost()
        try {
            val rt = ScriptRuntime(
                ScriptHostRegistry().apply { register(host) },
                services = ScriptServices(spawner = object : ScriptSpawner {}),
                sceneRoot = { scene },
                onError = { errors += it },
                logSink = { _, m -> logs += m.substringAfter("] ") },
                readSource = { source },
            )
            rt.update(listOf(ScriptComponent("thrower.ts").also { thrower.addComponent(it) }), 0.1f)
        } finally {
            host.close()
        }

        assertEquals(emptyList(), errors)
        assertEquals(listOf("body 0.5 true", "parts 3 Cab,Wheel,Bed"), logs)
        val rb = assertNotNull(scene.children.firstOrNull { it.name == "Sphere" }?.getComponent<RigidBody3D>())
        assertEquals(0.5f, rb.gravityScale)
        assertTrue(rb.useCCD)
    }
}
