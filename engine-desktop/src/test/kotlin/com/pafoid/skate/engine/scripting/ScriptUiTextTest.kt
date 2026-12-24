package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector4f
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Scripts reach an entity's UiText through getComponent and set its label. */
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

    private fun assertEdge(path: String, source: String, host: ScriptHost) {
        val (text, _) = run(path, source, host)
        assertEquals(Vector4f(1f, 0f, 0f, 0.5f), text.outlineColor)
        assertEquals(3f, text.outlineWidth)
        assertEquals(Vector4f(0f, 0.25f, 0f, 0.6f), text.shadowColor)
        assertEquals(listOf(1.5f, -2f), listOf(text.shadowX, text.shadowY))
    }

    @Test
    fun KotlinScript_SetsTheOutlineAndTheShadow() = assertEdge(
        "Assets/Scripts/Hud.kts",
        """
        fun onCreate(ctx: ScriptContext) {
            ctx.scene.find("Score")?.getComponent<ScriptUiText>()?.apply {
                outlineColor = Vector4f(1f, 0f, 0f, 0.5f)
                outlineWidth = shadowX + 3f
                shadowColor = shadowColor.apply { y = 0.25f }
                shadowX = 1.5f
                shadowY = -2f
            }
        }
        """.trimIndent(),
        KotlinScriptHost(),
    )

    @Test
    fun LuaScript_SetsTheOutlineAndTheShadow() = assertEdge(
        "Assets/Scripts/Hud.lua",
        """
        function onCreate(ctx)
          local t = ctx.scene.find("Score").getComponent("UiText")
          t.outlineColor = { x = 1, y = 0, z = 0, w = 0.5 }
          t.outlineWidth = t.shadowX + 3
          t.shadowColor.y = 0.25
          t.shadowX = 1.5
          t.shadowY = -2
        end
        """.trimIndent(),
        LuaScriptHost(),
    )

    @Test
    fun TypeScript_SetsTheOutlineAndTheShadow() = assertEdge(
        "Assets/Scripts/Hud.ts",
        """
        export function onCreate(ctx: any) {
          const t = ctx.scene.find("Score").getComponent("UiText");
          t.outlineColor = { x: 1, y: 0, z: 0, w: 0.5 };
          t.outlineWidth = t.shadowX + 3;
          t.shadowColor.y = 0.25;
          t.shadowX = 1.5;
          t.shadowY = -2;
        }
        """.trimIndent(),
        tsHost,
    )
}
