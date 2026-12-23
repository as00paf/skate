package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.Executor

/** A title screen's Options button: the game's script shows the scene's pause menu as an options page. */
class PauseMenuAsOptionsTest {

    private val path = "Assets/Scripts/Title.lua"
    private val source = """
        function onCreate(ctx)
          ctx.events.on("ui.clicked", function(e)
            if e.entity.name == "OptionsButton" then
              ctx.scene.find("PauseMenu").getComponent("UiElement").visible = true
            end
          end)
        end
    """.trimIndent()

    private var frame = UiInputFrame()
    private var volume = 0.5f
    private val events = EventSystem()
    private val errors = ArrayList<ScriptErrorEvent>()
    private val manager = SystemManager()
    private val hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) }
    private val scripting = ScriptingSystem(
        LoggerService(), events,
        compileExecutor = Executor(Runnable::run),
        readBytes = { if (it == path) source.toByteArray() else null },
        hosts = hosts,
    )
    private val mode = GameOption("demo.mode", listOf("a", "b", "c"), "a", { "mode.$it" }, {})
    private val pause = PauseMenuSystem(
        setFrozen = { manager.paused = it },
        volume = { volume },
        setVolume = { volume = it },
        options = GameOptions().also { it.register(mode) },
    )
    private val scene = playingLevel().also { level ->
        level.addChild(GameObject("Title").addComponent(UICanvasComponent()).apply {
            addChild(GameObject("OptionsButton").apply {
                addComponent(UIElementComponent(width = 300f, height = 80f))
                addComponent(UIButtonComponent(labelKey = "menu.options"))
            })
        })
        level.addChild(GameObject("Script").addComponent(Transform()).addComponent(ScriptComponent(path)))
    }
    private val menu = requireNotNull(PauseMenu.find(scene, PauseMenu.NAME))
    private val canvas = requireNotNull(menu.getComponent<UICanvasComponent>())
    private val panel = requireNotNull(PauseMenu.find(menu, PauseMenu.PANEL))

    init {
        events.subscribe<ScriptErrorEvent> { errors += it }
        val layout = UiLayoutSystem(screen = { UiScreenSize(1920, 1080) })
        val input = UiInputSystem { frame }.also {
            it.onPause = pause::openOnPause
            it.events = events
        }
        listOf(scripting, pause, layout, input).forEach(manager::addSystem)
        manager.start()
        manager.loadScene(scene)
        step()
    }

    @AfterEach
    fun cleanup() {
        manager.destroy()
        hosts.closeAll()
    }

    private fun step(f: UiInputFrame = UiInputFrame()) {
        frame = f
        manager.update(1f / 60f)
    }

    private fun press(name: String) {
        requireNotNull(PauseMenu.find(scene, name)?.getComponent<UIElementComponent>()) { "no $name" }.requestFocus()
        step()
        step(UiInputFrame(confirm = true))
        step()
        assertEquals(emptyList<Any>(), errors.map { it.error })
    }

    private fun openFromTheTitle() {
        press("OptionsButton")
        assertTrue(pause.isOpen)
    }

    private fun rows() = panel.children.map { it.name }

    private fun label(name: String) = PauseMenu.find(menu, name)?.getComponent<UIButtonComponent>()?.labelKey

    private fun slider() = PauseMenu.find(menu, PauseMenu.VOLUME)?.getComponent<UISliderComponent>()?.value

    private val optionsPage = listOf(
        PauseMenu.TITLE, PauseMenu.RESUME, PauseMenu.LANGUAGE, "Option:demo.mode",
        PauseMenu.VOLUME_LABEL, PauseMenu.VOLUME,
    )

    @Test
    fun openedTwice_ShowsEachRowOnce_WithCurrentValues() {
        openFromTheTitle()
        assertEquals(optionsPage, rows())
        assertEquals("mode.a", label("Option:demo.mode"))
        assertEquals(0.5f, slider())

        press(PauseMenu.RESUME)
        assertFalse(pause.isOpen)
        volume = 0.2f
        pause.cycle(mode)

        openFromTheTitle()
        assertEquals(optionsPage, rows())
        assertEquals("mode.b", label("Option:demo.mode"))
        assertEquals(0.2f, slider())
    }

    @Test
    fun optionsPage_LeavesTheGameRunning_AndReadsBack() {
        openFromTheTitle()

        assertFalse(manager.paused)
        assertFalse(pause.freezesGame)
        assertEquals("pause.back", label(PauseMenu.RESUME))
        assertEquals("pause.options", PauseMenu.find(panel, PauseMenu.TITLE)?.getComponent<UITextComponent>()?.key)

        step(UiInputFrame(cancel = true, pause = true))
        assertFalse(canvas.visible, "Esc closes it")
        step()
        assertFalse(pause.isOpen, "and does not open the pause menu")
    }

    @Test
    fun aLabelTheGameWrote_StaysOnTheOptionsPage() {
        val scene = playingLevel()
        val resume = requireNotNull(PauseMenu.find(scene, PauseMenu.RESUME)?.getComponent<UIButtonComponent>())
        resume.labelKey = "options.done"
        manager.loadScene(scene)

        pause.openOptions()

        assertEquals("options.done", resume.labelKey)
    }

    @Test
    fun thePauseMenuOpenedAfterTheOptionsPage_HasItsOwnRowsBack() {
        val authored = rows()
        openFromTheTitle()
        press(PauseMenu.RESUME)

        pause.open()

        assertTrue(manager.paused)
        assertEquals(authored, rows())
        assertEquals("pause.resume", label(PauseMenu.RESUME))
        assertEquals("pause.title", PauseMenu.find(panel, PauseMenu.TITLE)?.getComponent<UITextComponent>()?.key)
    }

    @Test
    fun turningTheEntityOffAndOn_AddsNoRowTwice() {
        val authored = rows()
        val height = panel.getComponent<UIElementComponent>()?.height
        repeat(2) {
            openFromTheTitle()
            menu.isEnabled = false
            step()
            menu.isEnabled = true
            step()
        }

        assertEquals(authored, rows())
        assertEquals(height, panel.getComponent<UIElementComponent>()?.height)
        openFromTheTitle()
        assertEquals(optionsPage, rows())
    }

    @Test
    fun aScriptHidingThePauseMenu_ResumesTheGame() {
        pause.open()
        assertTrue(manager.paused)

        canvas.visible = false
        step()

        assertFalse(manager.paused)
        assertFalse(pause.isOpen)
    }

    @Test
    fun aMenuThatDoesNotOpenOnPause_StaysClosedOnEsc_ButOpensFromTheScript() {
        requireNotNull(menu.getComponent<PauseMenuComponent>()).opensOnPause = false

        step(UiInputFrame(cancel = true, pause = true))
        step()
        assertFalse(pause.isOpen)
        pause.isShowing = true
        assertFalse(pause.isOpen, "nor when the app goes to the background")

        openFromTheTitle()
    }
}
