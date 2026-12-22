package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.scripting.runtime.ScriptSpawner
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The TypeScript host (desktop only) spawns, disables, re-enables and reparents, as the Kotlin and Lua tests do. */
class ScriptSpawnTypeScriptTest {

    @Test
    fun TypeScript_SpawnsDisablesEnablesAndReparents() {
        val scene = Scene()
        val hand = GameObject("Hand").addComponent(Transform(Vector3f(10f, 0f, 0f))).also { scene.addChild(it) }
        val thrower = GameObject("Thrower").addComponent(Transform()).also { scene.addChild(it) }
        val spawner = object : ScriptSpawner {
            override fun prefab(reference: String): GameObject? =
                if (reference == "Prefabs/Snowball.prefab") GameObject("Snowball").addComponent(Transform()) else null
        }
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()
        val source = """
            export function onCreate(ctx: any) {
              const ball = ctx.scene.spawn("Prefabs/Snowball.prefab", { x: 1, y: 2, z: 3 });
              ctx.log.info("spawned " + ball.name + " " + ball.active);
              ball.active = false;
              ctx.log.info("disabled " + ball.active);
              ball.active = true;
              const moved = ball.setParent(ctx.scene.find("Hand"));
              ctx.log.info("under " + ball.parent.name + " " + moved);
              const post = ctx.scene.spawnPrimitive("cylinder", { x: 0, y: 0, z: 5 }, ball, "dynamic");
              post.visible = false;
              ctx.log.info("post " + post.parent.name + " " + post.visible + " " + ctx.scene.spawn("nothing"));
            }
        """.trimIndent()
        val host = TypeScriptHost()
        try {
            val rt = ScriptRuntime(
                ScriptHostRegistry().apply { register(host) },
                services = ScriptServices(spawner = spawner),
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
        assertEquals(
            listOf("spawned Snowball true", "disabled false", "under Hand true", "post Snowball false null"),
            logs.filterNot { it.startsWith("Cannot spawn") },
        )
        val ball = assertNotNull(hand.children.firstOrNull { it.name == "Snowball" })
        assertTrue(ball.isEnabled)
        assertTrue(Vector3f(-9f, 2f, 3f).distance(ball.requireComponent<Transform>().translation) < 1e-4f)
        val post = assertNotNull(ball.children.firstOrNull { it.name == "Cylinder" })
        assertSame(ball, post.parent)
        assertEquals(BodyType.Dynamic, post.getComponent<RigidBody3D>()?.bodyType)
    }
}
