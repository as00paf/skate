package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The shared pause menu, run as Engine wires it (cancel fallback, freeze through SystemManager.paused). */
class PauseMenuSystemTest {

    private class Simulation : System() {
        var time = 0f
        override fun update(dt: Float) { time += dt }
    }

    private var frame = UiInputFrame()
    private val deferred = ArrayDeque<() -> Unit>()
    private var restarts = 0
    private var quits = 0
    private var volume = 0.4f
    private var language = "en"

    private val contexts = InputContextStack.withDefaults()
    private val manager = SystemManager()
    private val sim = Simulation()
    private val pause = PauseMenuSystem(
        setFrozen = { manager.paused = it },
        actions = PauseMenuActions(restart = { restarts++ }, quit = { quits++ }),
        toggleLanguage = { language = if (language == "fr") "en" else "fr" },
        volume = { volume },
        setVolume = { volume = it },
        defer = { deferred.addLast(it) },
        inputContexts = { contexts },
    )
    private val input = UiInputSystem { frame }.also { it.onPause = pause::open }
    private val scene = playingLevel().also { it.isRunning = false }

    init {
        listOf(sim, pause, UiLayoutSystem(screen = { UiScreenSize(1920, 1080) }), input).forEach { manager.addSystem(it) }
        manager.start()
        manager.loadScene(scene)
    }

    /** One Engine frame: systems, then the work deferred to the end of the frame. */
    private fun step(f: UiInputFrame = UiInputFrame()) {
        frame = f
        manager.update(1f / 60f)
        while (deferred.isNotEmpty()) deferred.removeFirst().invoke()
    }

    private fun esc() = step(UiInputFrame(cancel = true, pause = true))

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

    private fun play() {
        scene.isRunning = true
        step()
    }

    @Test
    fun Esc_TogglesThePauseMenu_AndFreezesTheSimulation() {
        play()
        assertSame(scene, pause.menu.orFail().parent, "the scene's own menu runs")
        esc()
        assertTrue(pause.isOpen)
        assertTrue(manager.paused)
        val frozen = sim.time
        repeat(30) { step() }
        assertEquals(frozen, sim.time, "simulation advanced while paused")

        esc()
        assertFalse(pause.isOpen)
        assertFalse(manager.paused)
        step()
        assertTrue(sim.time > frozen)
    }

    @Test
    fun Esc_WhileEditing_DoesNothing() {
        step()
        esc()
        assertFalse(pause.isOpen)
        assertFalse(manager.paused)
        assertNull(pause.menu, "nothing is bound while editing")
    }

    @Test
    fun GameCanvasWithOwnCancel_ClosesFirst() {
        var dialogClosed = 0
        scene.addChild(GameObject("Dialog").apply {
            addComponent(UICanvasComponent().also { it.onCancel = { dialogClosed++ } })
        })
        play()
        esc()
        assertEquals(1, dialogClosed)
        assertFalse(pause.isOpen)
    }

    @Test
    fun Resume_Restart_Quit_Language_Volume() {
        play()
        esc()
        assertEquals(
            0.4f,
            PauseMenu.find(pause.menu.orFail(), PauseMenu.VOLUME).orFail().requireComponent<UISliderComponent>().value,
        )

        click(PauseMenu.LANGUAGE)
        assertEquals("fr", language)
        assertTrue(pause.isOpen)

        click(PauseMenu.RESUME)
        assertFalse(pause.isOpen)
        assertFalse(manager.paused)

        esc()
        click(PauseMenu.RESTART)
        assertEquals(1, restarts)
        assertFalse(pause.isOpen, "Restart resumes play")
        assertFalse(manager.paused)

        esc()
        click(PauseMenu.QUIT)
        assertEquals(1, quits)
    }

    @Test
    fun StopWhilePaused_ClosesTheMenu_AndTheSceneKeepsIt() {
        play()
        esc()
        scene.isRunning = false
        step()
        assertFalse(pause.isOpen)
        assertFalse(manager.paused)
        assertSame(scene, pause.menu.orFail().parent)
    }

    @Test
    fun SceneChangeWhilePaused_HidesTheMenu_AndTheNewSceneRuns() {
        play()
        esc()
        assertTrue(pause.isOpen && manager.paused)
        val next = playingLevel()
        manager.loadScene(next)
        assertFalse(pause.isOpen, "menu still visible over the new scene")
        assertFalse(manager.paused)
        val before = sim.time
        step()
        assertTrue(sim.time > before, "the new scene does not run")
        assertFalse(pause.isOpen)
        esc()
        assertTrue(pause.isOpen && manager.paused)
    }

    @Test
    fun SceneReload_BindsTheNewScenesMenu() {
        play()
        val old = pause.menu
        val reloaded = playingLevel()
        manager.loadScene(reloaded)
        step()
        assertSame(reloaded, pause.menu.orFail().parent)
        assertTrue(old !== pause.menu)
    }

    @Test
    fun ASceneWithoutAPauseMenu_GetsNone_AndEscDoesNothing() {
        val plain = Scene("Racing").also { it.isRunning = true }
        manager.loadScene(plain)
        step()
        esc()
        assertTrue(plain.children.isEmpty(), "no entity was added")
        assertNull(pause.menu)
        assertFalse(pause.isOpen)
        assertFalse(manager.paused)
    }

    /** While open the menu holds `ui` above everything, so gameplay (and scripts, characters) read nothing. */
    @Test
    fun PauseMenu_HoldsBlockingUiContextWhileOpen() {
        play()
        assertTrue(contexts.isActive(InputContext.GAMEPLAY))
        esc()
        assertTrue(pause.isOpen)
        val top = contexts.entries().first()
        assertEquals(InputContext.UI, top.context)
        assertEquals(ContextBlocking.ALL, top.blocking)
        assertFalse(contexts.isActive(InputContext.GAMEPLAY))
        assertTrue(contexts.isActive(InputContext.UI))
        esc()
        assertFalse(pause.isOpen)
        assertTrue(contexts.isActive(InputContext.GAMEPLAY))
        assertEquals(2, contexts.entries().size, "only the base stack is left")
    }

    @Test
    fun PauseMenu_ReleasesItsContextWhenPlayStopsOrTheSceneReloads() {
        play()
        esc()
        scene.isRunning = false
        step()
        assertTrue(contexts.isActive(InputContext.GAMEPLAY), "Stop closes the menu and its context")

        play()
        esc()
        manager.loadScene(Scene("Other"))
        assertTrue(contexts.isActive(InputContext.GAMEPLAY), "a new scene starts unblocked")
        assertEquals(2, contexts.entries().size)
    }
}
