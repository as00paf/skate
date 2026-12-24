package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.settings.GameUiView
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UiRectF
import com.pafoid.skate.engine.ui.UiRenderSystem
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GameUiViewSystemTest {
    private val scene = Scene("Level")
    private val hud = canvas("Hud")
    private val panel = image("Panel", hud)
    private val title = image("Title", panel)
    private val icon = image("Icon", title)
    private val sibling = image("Sibling", panel)
    private val countdown = image("Countdown", hud)
    private val menu = canvas("Menu")
    private val button = image("Button", menu)

    private var view = GameUiView.ALL
    private var playing = false
    private val list = UiDrawList()
    private val systems = SystemManager()
    private val ui = UiRenderSystem({ list }, mockk<StringManager>(relaxed = true), { null }, { null })

    init {
        systems.addSystem(ui)
        systems.addSystem(GameUiViewSystem({ view }, { playing }, systems, { list }))
        systems.loadScene(scene)
    }

    private fun canvas(name: String) = GameObject(name).also {
        it.addComponent(UICanvasComponent())
        scene.addChild(it)
    }

    private fun image(name: String, parent: GameObject) = GameObject(name).also {
        it.addComponent(UIElementComponent().apply { rect = UiRectF(0f, 0f, 10f, 10f) })
        it.addComponent(UIImageComponent())
        parent.addChild(it)
    }

    private fun opacity(go: GameObject) = go.requireComponent<UIElementComponent>().opacity

    private fun frame(): Int {
        list.clear()
        systems.render()
        return list.quadCount
    }

    @Test
    fun GameUiView_AllWithNothingSelected_DrawsEveryCanvasThroughTheEngine() {
        assertEquals(6, frame())
        assertTrue(ui.enabled)
    }

    @Test
    fun GameUiView_Hidden_DrawsNoGameUiInEditMode() {
        view = GameUiView.HIDDEN
        scene.selectedGameObject = title

        assertEquals(0, frame())
        assertFalse(ui.enabled)
    }

    @Test
    fun GameUiView_SelectedCanvas_DrawsOnlyTheSelectedElementsCanvas() {
        view = GameUiView.SELECTED_CANVAS
        scene.selectedGameObject = button

        assertEquals(1, frame())
    }

    @Test
    fun GameUiView_SelectedCanvasWithCanvasSelected_DrawsThatCanvas() {
        view = GameUiView.SELECTED_CANVAS
        scene.selectedGameObject = hud

        assertEquals(5, frame())
    }

    @Test
    fun GameUiView_SelectedCanvasWithoutUiSelection_DrawsNothing() {
        view = GameUiView.SELECTED_CANVAS
        val crate = GameObject("Crate").also { scene.addChild(it) }
        scene.selectedGameObject = crate

        assertEquals(0, frame())
    }

    @Test
    fun GameUiView_Play_DrawsTheWholeUiAndRestoresTheEngineRenderer() {
        view = GameUiView.HIDDEN
        frame()
        playing = true

        assertEquals(6, frame())
        assertTrue(ui.enabled)
    }

    @Test
    fun GameUiView_BackToAll_TurnsTheEngineRendererBackOn() {
        view = GameUiView.HIDDEN
        frame()
        view = GameUiView.ALL

        assertEquals(6, frame())
        assertTrue(ui.enabled)
    }

    @Test
    fun GameUiView_RendererTurnedOffElsewhere_StaysOffAndDrawsNothing() {
        ui.enabled = false
        view = GameUiView.HIDDEN
        frame()
        view = GameUiView.ALL

        assertEquals(0, frame())
        assertFalse(ui.enabled)
    }

    @Test
    fun GameUiView_SelectedElement_DimsOnlyTheOtherBranchesOfItsCanvas() {
        val dimmed = GameUiViewPlanner.dimmedElements(title, hud)

        assertEquals(
            listOf(sibling, countdown).map { it.getComponent<UIElementComponent>() },
            dimmed,
        )
    }

    @Test
    fun GameUiView_DrawWithSelection_DimsOthersDuringTheDrawAndRestoresOpacity() {
        scene.selectedGameObject = title
        val plan = GameUiViewPlanner.plan(GameUiView.ALL, false, title, listOf(hud, menu)) ?: error("no plan")
        val seen = HashMap<String, Float>()

        GameUiViewPlanner.draw(plan, list) { _, _ ->
            listOf(panel, title, icon, sibling, countdown, button).forEach { seen[it.name] = opacity(it) }
        }

        assertEquals(1f, seen["Panel"])
        assertEquals(1f, seen["Title"])
        assertEquals(1f, seen["Icon"])
        assertEquals(GameUiViewPlanner.DIM_OPACITY, seen["Sibling"])
        assertEquals(GameUiViewPlanner.DIM_OPACITY, seen["Countdown"])
        assertEquals(1f, seen["Button"])
        listOf(sibling, countdown).forEach { assertEquals(1f, opacity(it)) }
    }

    @Test
    fun GameUiView_DrawThrows_StillRestoresOpacity() {
        sibling.requireComponent<UIElementComponent>().opacity = 0.7f
        val plan = GameUiViewPlanner
            .plan(GameUiView.ALL, playing = false, selected = title, canvases = listOf(hud)).orFail()

        runCatching { GameUiViewPlanner.draw(plan, list) { _, _ -> error("draw failed") } }

        assertEquals(0.7f, opacity(sibling))
    }

    @Test
    fun GameUiView_AllWithElementSelected_DrawsEverythingAndLeavesOpacityUnchanged() {
        scene.selectedGameObject = title

        assertEquals(6, frame())
        assertFalse(ui.enabled)
        assertEquals(1f, opacity(sibling))
    }

    @Test
    fun GameUiView_Plan_NullInPlayAndForAllWithoutUiSelection() {
        assertNull(GameUiViewPlanner.plan(GameUiView.HIDDEN, playing = true, selected = title, canvases = listOf(hud)))
        assertNull(GameUiViewPlanner.plan(GameUiView.ALL, playing = false, selected = null, canvases = listOf(hud)))
        assertNull(GameUiViewPlanner.plan(GameUiView.ALL, playing = false, selected = hud, canvases = listOf(hud)))
    }

    @Test
    fun GameUiView_Next_CyclesAllSelectedCanvasHidden() {
        assertEquals(GameUiView.SELECTED_CANVAS, GameUiView.ALL.next)
        assertEquals(GameUiView.HIDDEN, GameUiView.SELECTED_CANVAS.next)
        assertEquals(GameUiView.ALL, GameUiView.HIDDEN.next)
    }
}
