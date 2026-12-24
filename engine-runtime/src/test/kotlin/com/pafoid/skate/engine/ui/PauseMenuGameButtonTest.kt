package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.Executor

/**
 * A game's own button in the stock pause menu's panel (CrashBang's "Title screen"): clicking it while the menu is open
 * leaves the menu open and sends `ui.clicked` to the game's script. Scripts get their events while paused once the
 * scripting system runs while paused; before that, the click is queued and the handler runs on the first
 * frame after Resume.
 */
class PauseMenuGameButtonTest {

    private val path = "Assets/Scripts/Hud.lua"
    private val source = """
        function onCreate(ctx)
          ctx.events.on("ui.clicked", function(e)
            ctx.log.info("clicked " .. e.entity.name)
          end)
        end
    """.trimIndent()

    private var frame = UiInputFrame()
    private val events = EventSystem()
    private val logger = LoggerService()
    private val errors = ArrayList<ScriptErrorEvent>()
    private val manager = SystemManager()
    private val hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) }
    private val scripting = ScriptingSystem(
        logger, events,
        compileExecutor = Executor(Runnable::run),
        readBytes = { if (it == path) source.toByteArray() else null },
        hosts = hosts,
    )
    private val pause = PauseMenuSystem(setFrozen = { manager.paused = it })
    private val input = UiInputSystem { frame }.also {
        it.onPause = pause::open
        it.events = events
    }
    private val scene = playingLevel().also { level ->
        PauseMenu.find(level, PauseMenu.PANEL).orFail().addChild(GameObject(TITLE).apply {
            addComponent(UIElementComponent(height = 80f))
            addComponent(UIButtonComponent(labelKey = "menu.to_title"))
        })
        level.addChild(GameObject("Hud").addComponent(Transform()).addComponent(ScriptComponent(path)))
    }

    init {
        events.subscribe<ScriptErrorEvent> { errors += it }
        val layout = UiLayoutSystem(screen = { UiScreenSize(1920, 1080) })
        listOf(scripting, pause, layout, input).forEach(manager::addSystem)
        manager.start()
        manager.loadScene(scene)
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

    private fun click(name: String) {
        val go = PauseMenu.find(pause.menu.orFail(), name).orFail()
        val r = go.requireComponent<UIElementComponent>().rect
        val s = pause.menu.orFail().requireComponent<UICanvasComponent>().scale
        val x = (r.x + r.w / 2f) * s
        val y = (r.y + r.h / 2f) * s
        step(UiInputFrame(x, y))
        step(UiInputFrame(x, y, pointerDown = true, pointerPressed = true))
        step(UiInputFrame(x, y, pointerReleased = true))
    }

    private fun clicks(): List<String> {
        assertEquals(emptyList<Any>(), errors.map { it.error })
        return logger.logs.map { it.message.substringAfter("] ") }.filter { it.startsWith("clicked") }
    }

    @Test
    fun aGameButtonInTheOpenMenu_ReachesItsScript_AndKeepsTheMenuOpen() {
        step()
        step(UiInputFrame(cancel = true, pause = true))
        assertTrue(pause.isOpen)

        click(TITLE)
        step()

        assertTrue(pause.isOpen, "a game button does not close the menu")
        val beforeResume = clicks()
        click(PauseMenu.RESUME)
        assertFalse(pause.isOpen)
        step()

        if (scripting.runsWhilePaused) {
            val why = "scripts run while paused: the handler runs while the menu is open"
            assertEquals(listOf("clicked $TITLE"), beforeResume, why)
        } else {
            val why = "scripts are frozen with the game: the handler waits for Resume"
            assertEquals(emptyList<String>(), beforeResume, why)
        }
        val handled = listOf("clicked $TITLE", "clicked ${PauseMenu.RESUME}")
        assertEquals(handled, clicks(), "each click is handled once, in order")
    }

    private companion object {
        const val TITLE = "TitleButton"
    }
}
