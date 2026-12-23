package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.api.ScriptUiElement
import com.pafoid.skate.engine.scripting.api.getComponent
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiButtonClicked
import com.pafoid.skate.engine.ui.UiInputFrame
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.testing.orFail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Scripts show and hide UI panels, buttons and canvases through `UiElement`, and give a button the focus. */
class ScriptUiElementTest {

    private val canvas = GameObject("Canvas").apply { addComponent(Transform()); addComponent(UICanvasComponent()) }
    private val menu = GameObject("Menu").apply {
        addComponent(Transform())
        addComponent(UIElementComponent(visible = false).stretched())
    }
    private val resume = GameObject("Resume").apply {
        addComponent(Transform())
        addComponent(UIElementComponent().placed(0f, 0f, 100f, 100f, 200f, 80f))
        addComponent(UIButtonComponent(labelKey = "menu.resume"))
    }

    init {
        canvas.addChild(menu)
        menu.addChild(resume)
    }

    private fun element(go: GameObject) = go.requireComponent<UIElementComponent>()

    @Test
    fun LuaScript_ShowsAPanelAndFocusesItsButton_ConfirmAloneClicksIt() {
        val scene = Scene("menu")
        scene.addChild(canvas)
        val script = ScriptComponent("Assets/Scripts/Menu.lua")
        scene.addChild(GameObject("Menus").apply { addComponent(Transform()); addComponent(script) })
        val logs = mutableListOf<String>()
        val errors = mutableListOf<ScriptError>()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(LuaScriptHost()) },
            sceneRoot = { scene },
            onError = { errors += it },
            logSink = { _, m -> logs += m },
            readSource = {
                """
                function onCreate(ctx)
                  local menu = ctx.scene.find("Menu").getComponent("UiElement")
                  ctx.log.info("before " .. tostring(menu.visible) .. " " .. tostring(menu.interactable))
                  menu.visible = true
                  local resume = ctx.scene.find("Resume").getComponent("UiElement")
                  resume.focus()
                end
                """.trimIndent()
            },
            reloadCheckInterval = 0f,
        )
        runtime.update(listOf(script), 1f / 60f)
        assertEquals(emptyList(), errors, logs.joinToString("\n"))
        assertEquals(listOf("before false true"), logs.map { it.substringAfter("] ") })
        assertTrue(element(menu).visible)

        val screen = UiScreenSize(1920, 1080)
        val layout = UiLayoutSystem(screen = { screen })
        val events = EventSystem()
        val clicks = mutableListOf<GameObject>()
        events.subscribe(UiButtonClicked::class) { clicks += it.button }
        val input = UiInputSystem { UiInputFrame() }.also { it.events = events }
        fun frame(f: UiInputFrame) {
            layout.layoutCanvas(canvas, screen)
            input.process(listOf(canvas), f)
        }
        frame(UiInputFrame())
        assertEquals(resume.uId, input.focusedId)
        frame(UiInputFrame(confirm = true))
        assertEquals(listOf(resume), clicks)
    }

    @Test
    fun KotlinFacade_HidesAButton_AndSwitchesACanvasOff() {
        val button = ScriptEntityImpl(resume).getComponent<ScriptUiElement>().orFail()
        button.visible = false
        button.interactable = false
        assertFalse(element(resume).visible)
        assertFalse(element(resume).interactable)
        assertFalse(button.focused)

        val canvasFacade = ScriptEntityImpl(canvas).getComponent<ScriptUiElement>().orFail()
        canvasFacade.visible = false
        assertFalse(
            canvas.requireComponent<UICanvasComponent>().visible, "a canvas without an element hides as a whole",
        )
        assertTrue(canvasFacade.interactable)
        canvasFacade.focus()
    }

    @Test
    fun AScriptReadsAndOverridesComputedVisibility() {
        element(resume).computedVisible = false
        canvas.requireComponent<UICanvasComponent>().computedVisible = false
        for (go in listOf(resume, canvas)) {
            val ui = ScriptEntityImpl(go).getComponent<ScriptUiElement>().orFail()
            assertFalse(ui.visible)
            ui.visible = true
            assertTrue(ui.visible)
        }
    }

    @Test
    fun KotlinFacade_FocusRequestsTheWidget() {
        ScriptEntityImpl(resume).getComponent<ScriptUiElement>().orFail().focus()
        assertTrue(element(resume).focusRequested)
    }

    @Test
    fun AnEntityWithoutUi_HasNoUiElement() {
        val plain = GameObject("Plain").apply { addComponent(Transform()); addComponent(UITextComponent()) }
        assertNull(ScriptEntityImpl(plain).component("UiElement"))
        val empty = GameObject("Empty").apply { addComponent(Transform()) }
        assertNull(ScriptEntityImpl(empty).getComponent<ScriptUiElement>())
    }
}
