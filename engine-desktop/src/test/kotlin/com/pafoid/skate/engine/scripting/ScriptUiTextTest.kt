package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector4f
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Lua and TypeScript scripts reach an entity's UiText through getComponent and set its label. */
class ScriptUiTextTest {

    private val tsHost = TypeScriptHost()

    @AfterTest
    fun close() = tsHost.close()

    private fun run(path: String, source: String, host: ScriptHost): Pair<UITextComponent, List<String>> {
        val text = UITextComponent(key = "hud.score", args = listOf("0"))
        val scene = Scene("hud")
        scene.addChild(GameObject("Score").apply { addComponent(Transform()); addComponent(UIElementComponent()); addComponent(text) })
        val script = ScriptComponent(path)
        scene.addChild(GameObject("Hud").apply { addComponent(Transform()); addComponent(script) })
        val logs = mutableListOf<String>()
        val errors = mutableListOf<ScriptError>()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            sceneRoot = { scene },
            onError = { errors += it },
            logSink = { _, m -> logs += m },
            readSource = { source },
            reloadCheckInterval = 0f,
        )
        runtime.update(listOf(script), 1f / 60f)
        assertEquals(emptyList(), errors, logs.joinToString("\n"))
        return text to logs
    }

    private fun assertLabelSet(text: UITextComponent, logs: List<String>) {
        assertEquals("hud.lives", text.key)
        assertEquals(listOf("3", "9"), text.args)
        assertEquals(Vector4f(1f, 0.5f, 0f, 1f), text.color)
        assertFalse(text.gameObject.orFail().requireComponent<UIElementComponent>().visible)
        assertEquals(listOf("before hud.score 0 1"), logs.map { it.substringAfter("] ") })
    }

    @Test
    fun LuaScript_SetsUiTextLabel() {
        val (text, logs) = run(
            "Assets/Scripts/Hud.lua",
            """
            function onCreate(ctx)
              local t = ctx.scene.find("Score").getComponent("UiText")
              ctx.log.info("before " .. t.key .. " " .. t.args[1] .. " " .. tostring(t.color.w))
              t.key = "hud.lives"
              t.args = { "3", 9 }
              t.color = { x = 1, y = 0.5, z = 0 }
              t.visible = false
            end
            """.trimIndent(),
            LuaScriptHost(),
        )
        assertLabelSet(text, logs)
    }

    @Test
    fun LuaScript_UiTextColorProxy_WritesThrough() {
        val (text, _) = run(
            "Assets/Scripts/Hud.lua",
            """
            function onCreate(ctx)
              ctx.scene.find("Score").getComponent("UiText").color.y = 0.25
            end
            """.trimIndent(),
            LuaScriptHost(),
        )
        assertEquals(Vector4f(1f, 0.25f, 1f, 1f), text.color)
    }

    @Test
    fun TypeScript_UiTextColorProxy_WritesThrough() {
        val (text, _) = run(
            "Assets/Scripts/Hud.ts",
            """
            export function onCreate(ctx: any) {
              ctx.scene.find("Score").getComponent("UiText").color.y = 0.25;
            }
            """.trimIndent(),
            tsHost,
        )
        assertEquals(Vector4f(1f, 0.25f, 1f, 1f), text.color)
    }

    @Test
    fun TypeScript_SetsUiTextLabel() {
        val (text, logs) = run(
            "Assets/Scripts/Hud.ts",
            """
            export function onCreate(ctx: any) {
              const t = ctx.scene.find("Score").getComponent("UiText");
              ctx.log.info("before " + t.key + " " + t.args[0] + " " + t.color.w);
              t.key = "hud.lives";
              t.args = ["3", "9"];
              t.color = { x: 1, y: 0.5, z: 0 };
              t.visible = false;
            }
            """.trimIndent(),
            tsHost,
        )
        assertLabelSet(text, logs)
    }
}
