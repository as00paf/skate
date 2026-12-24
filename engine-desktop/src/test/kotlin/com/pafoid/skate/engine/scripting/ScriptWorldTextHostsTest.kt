package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import org.joml.Vector4f
import kotlin.test.Test
import kotlin.test.assertEquals

/** Scripts of every language read and set the key, args, text and colour of a label in the 3D world. */
class ScriptWorldTextHostsTest {
    private val label = WorldTextComponent(
        key = "sign.score",
        args = listOf("0"),
        text = "plain",
        color = Vector4f(0.25f, 0.5f, 0.75f, 0.5f),
    )

    private fun check(host: ScriptHost, path: String, source: String) {
        val script = ScriptComponent(path)
        val scene = Scene("signs")
        scene.addChild(GameObject("Sign").addComponent(Transform()).addComponent(label))
        scene.addChild(GameObject("Plain").addComponent(Transform()).addComponent(script))
        val said = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            sceneRoot = { scene },
            onError = { errors += it.toString() },
            logSink = { _, message -> said += message.substringAfter("] ") },
            readSource = { source },
        )
        runtime.update(listOf(script), 1f / 60f)
        assertEquals(emptyList(), errors)
        assertEquals(listOf("read sign.score 0 plain true", "set true true", "none true"), said)
        assertEquals("sign.lives", label.key)
        assertEquals(listOf("3", "@sign.max"), label.args)
        assertEquals("Alex", label.text)
        assertEquals(Vector4f(1f, 0.5f, 0f, 0.25f), label.color)
    }

    @Test
    fun Kotlin_ReadsAndSetsTheLabel() = check(
        KotlinScriptHost(), "sign.kts",
        """
        onCreate { ctx ->
            val t = ctx.scene.find("Sign")!!.getComponent<ScriptWorldText>()!!
            val c = t.color == Vector4f(0.25f, 0.5f, 0.75f, 0.5f)
            ctx.log.info("read " + t.key + " " + t.args[0] + " " + t.text + " " + c)
            t.key = "sign.lives"
            t.args = listOf("3", "@sign.max")
            t.text = "Alex"
            t.color = Vector4f(1f, 0.5f, 0f, 1f)
            val opaque = t.color.w == 1f
            t.color = t.color.apply { w = 0.25f }
            ctx.log.info("set " + (t.key == "sign.lives" && t.args.size == 2 && t.text == "Alex") + " " + opaque)
            ctx.log.info("none " + (ctx.entity.getComponent<ScriptWorldText>() == null))
        }
        """.trimIndent(),
    )

    @Test
    fun Lua_ReadsAndSetsTheLabel_AndAColourFieldWriteIsStored() = check(
        LuaScriptHost(), "sign.lua",
        """
        function onCreate(ctx)
          local t = ctx.scene.find("Sign").getComponent("WorldText")
          local c = t.color
          local same = c.x == 0.25 and c.y == 0.5 and c.z == 0.75 and c.w == 0.5
          ctx.log.info("read " .. t.key .. " " .. t.args[1] .. " " .. t.text .. " " .. tostring(same))
          t.key = "sign.lives"
          t.args = { 3, "@sign.max" }
          t.text = "Alex"
          t.color = { x = 1, y = 0.5, z = 0 }
          local opaque = t.color.w == 1
          t.color.w = 0.25
          ctx.log.info("set " .. tostring(t.key == "sign.lives" and #t.args == 2 and t.text == "Alex") .. " " .. tostring(opaque))
          ctx.log.info("none " .. tostring(ctx.entity.getComponent("WorldText") == nil))
        end
        """.trimIndent(),
    )

    @Test
    fun TypeScript_ReadsAndSetsTheLabel_AndAColourFieldWriteIsStored() {
        val host = TypeScriptHost()
        try {
            check(
                host, "sign.ts",
                """
                export function onCreate(ctx: any) {
                  const t = ctx.scene.find("Sign").getComponent("WorldText");
                  const c = t.color;
                  const same = c.x === 0.25 && c.y === 0.5 && c.z === 0.75 && c.w === 0.5;
                  ctx.log.info("read " + t.key + " " + t.args[0] + " " + t.text + " " + same);
                  t.key = "sign.lives";
                  t.args = [3, "@sign.max"];
                  t.text = "Alex";
                  t.color = { x: 1, y: 0.5, z: 0 };
                  const opaque = t.color.w === 1;
                  t.color.w = 0.25;
                  ctx.log.info("set " + (t.key === "sign.lives" && t.args.length === 2 && t.text === "Alex") + " " + opaque);
                  ctx.log.info("none " + (ctx.entity.getComponent("WorldText") === null));
                }
                """.trimIndent(),
            )
        } finally {
            host.close()
        }
    }
}
