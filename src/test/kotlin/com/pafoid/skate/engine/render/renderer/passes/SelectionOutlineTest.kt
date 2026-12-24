package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.editor.settings.SelectionOutlineSettings
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SelectionOutlineTest {
    private val scene = Scene()
    private val floor = mesh("Floor")
    private val board = GameObject("Skateboard") // physics root without a mesh
    private val deck = mesh("Deck")
    private val wheel = mesh("Wheel")
    private val selected = ArrayList<GameObject>()
    private val hovered = ArrayList<GameObject>()

    init {
        scene.addChild(floor)
        scene.addChild(board)
        board.addChild(deck)
        deck.addChild(wheel)
    }

    private fun mesh(name: String) = GameObject(name).apply {
        attachComponent(Transform())
        attachComponent(RenderComponent(model = mockk(relaxed = true)))
    }

    private fun collect() = SelectionOutline.collect(scene, selected, hovered)

    @AfterEach
    fun reset() = SelectionOutline.configure(SelectionOutline.DEFAULT_WIDTH, 1f, 0.6f, 0.1f)

    @Test
    fun SelectionOutline_ConfigureClampsWidthsOpacityAndColor() {
        SelectionOutline.configure(50f, 2f, -1f, 0.5f, hoverWidth = -3f, hoverOpacity = 4f)
        assertEquals(SelectionOutline.MAX_WIDTH, SelectionOutline.width)
        assertEquals(0f, SelectionOutline.hoverWidth)
        assertEquals(1f, SelectionOutline.hoverOpacity)
        assertEquals(1f, SelectionOutline.color.x)
        assertEquals(0f, SelectionOutline.color.y)
        assertEquals(0.5f, SelectionOutline.color.z)
    }

    @Test
    fun SelectionOutline_NaNFallsBackToDefaults() {
        SelectionOutline.configure(Float.NaN, Float.NaN, 1f, 1f, hoverWidth = Float.NaN, hoverOpacity = Float.NaN)
        assertEquals(SelectionOutline.DEFAULT_WIDTH, SelectionOutline.width)
        assertEquals(SelectionOutline.DEFAULT_HOVER_WIDTH, SelectionOutline.hoverWidth)
        assertEquals(SelectionOutline.DEFAULT_HOVER_OPACITY, SelectionOutline.hoverOpacity)
        assertEquals(0f, SelectionOutline.color.x)
    }

    @Test
    fun Collect_SelectedRootGathersEveryMeshOfItsHierarchy() {
        scene.selectedGameObject = board
        assertTrue(collect())
        assertEquals(listOf(deck, wheel), selected)
        assertTrue(hovered.isEmpty())
    }

    @Test
    fun Collect_HoverIsSeparateAndSelectionWins() {
        scene.selectedGameObject = deck
        scene.hoveredGameObject = board
        collect()
        assertEquals(listOf(deck, wheel), selected)
        assertTrue(hovered.isEmpty(), "the hovered hierarchy is already selected")

        scene.selectedGameObject = floor
        collect()
        assertEquals(listOf(floor), selected)
        assertEquals(listOf(deck, wheel), hovered)
    }

    @Test
    fun Collect_NothingWithoutSelectionOrHover() {
        assertFalse(collect())
        assertTrue(selected.isEmpty() && hovered.isEmpty())
    }

    @Test
    fun Collect_NothingWhileTheSceneRuns() {
        scene.selectedGameObject = board
        scene.isRunning = true
        assertFalse(collect())
        assertTrue(selected.isEmpty())
    }

    @Test
    fun Collect_ZeroWidthDropsThatOutline() {
        scene.selectedGameObject = floor
        scene.hoveredGameObject = board
        SelectionOutline.configure(0f, 1f, 1f, 1f)
        assertTrue(collect())
        assertTrue(selected.isEmpty())
        assertEquals(listOf(deck, wheel), hovered)

        SelectionOutline.configure(2f, 1f, 1f, 1f, hoverWidth = 0f)
        collect()
        assertEquals(listOf(floor), selected)
        assertTrue(hovered.isEmpty())
    }

    @Test
    fun Collect_SkipsHiddenObjectsAndDisabledRenderComponents() {
        scene.selectedGameObject = board
        deck.requireComponent<RenderComponent>().enabled = false
        collect()
        assertEquals(listOf(wheel), selected)

        deck.isVisible = false
        assertFalse(collect(), "a hidden object prunes its subtree")
    }

    @Test
    fun SelectionOutlineSettings_SanitizeHandEditedValues() {
        val s = SelectionOutlineSettings(widthPx = Float.NaN, color = listOf(1f), hoverWidthPx = 99f, hoverOpacity = -1f).sanitized()
        assertEquals(SelectionOutlineSettings.DEFAULT_WIDTH, s.widthPx)
        assertEquals(SelectionOutlineSettings.DEFAULT_COLOR, s.color)
        assertEquals(SelectionOutlineSettings.MAX_WIDTH, s.hoverWidthPx)
        assertEquals(0f, s.hoverOpacity)
    }
}
