package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A TypeScript script shows a menu panel, hides a button and asks for the focus through `UiElement`. */
class TypeScriptUiElementTest {

    private val host = TypeScriptHost()

    @AfterTest
    fun close() = host.close()

    @Test
    fun TypeScript_ShowsAPanel_HidesAButton_AndFocusesOne() {
        val menu = GameObject("Menu").apply {
            addComponent(Transform())
            addComponent(UIElementComponent(visible = false))
        }
        fun button(name: String) = GameObject(name).apply {
            addComponent(Transform()); addComponent(UIElementComponent()); addComponent(UIButtonComponent())
        }
        val resume = button("Resume")
        val quit = button("Quit")
        menu.addChild(resume)
        menu.addChild(quit)
        val canvas = GameObject("Canvas").apply {
            addComponent(Transform())
            addComponent(UICanvasComponent())
            addChild(menu)
        }
        val scene = Scene("menu")
        scene.addChild(canvas)
        val script = ScriptComponent("Assets/Scripts/Menu.ts")
        scene.addChild(GameObject("Menus").apply { addComponent(Transform()); addComponent(script) })
        val logs = mutableListOf<String>()
        val errors = mutableListOf<ScriptError>()
        val source = """
            export function onCreate(ctx: any) {
              const menu = ctx.scene.find("Menu").getComponent("UiElement");
              ctx.log.info("before " + menu.visible + " " + menu.focused);
              menu.visible = true;
              ctx.scene.find("Quit").getComponent("UiElement").visible = false;
              ctx.scene.find("Resume").getComponent("UiElement").focus();
            }
        """.trimIndent()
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
        assertEquals(listOf("before false false"), logs.map { it.substringAfter("] ") })
        assertTrue(menu.requireComponent<UIElementComponent>().visible)
        assertFalse(quit.requireComponent<UIElementComponent>().visible)
        assertTrue(resume.requireComponent<UIElementComponent>().focusRequested)
    }
}
