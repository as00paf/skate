package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.ui.windows.scene.HierarchyKeyNavigation.Key
import com.pafoid.skate.engine.ecs.GameObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class HierarchyKeyNavigationTest {
    private val root = GameObject("Root")
    private val a = GameObject("A").also { root.addChild(it) }
    private val b = GameObject("B").also { root.addChild(it) }
    private val c = GameObject("C")
    private val d = GameObject("D")
    private val rows = listOf(root, a, b, c, d)
    private var open = setOf(root)

    private fun step(key: Key, current: GameObject?, page: Int = 2) =
        HierarchyKeyNavigation.step(key, rows, current, { it in open }, page)

    @Test
    fun HierarchyKeys_UpDownMoveAndStopAtTheEnds() {
        assertEquals(b, step(Key.DOWN, a).select)
        assertEquals(a, step(Key.UP, b).select)
        assertEquals(root, step(Key.UP, root).select)
        assertEquals(d, step(Key.DOWN, d).select)
    }

    @Test
    fun HierarchyKeys_WithNothingSelectedDownTakesFirstAndUpTakesLast() {
        assertEquals(root, step(Key.DOWN, null).select)
        assertEquals(d, step(Key.UP, null).select)
    }

    @Test
    fun HierarchyKeys_PageHomeEndJumpAndClamp() {
        assertEquals(c, step(Key.PAGE_DOWN, a).select)
        assertEquals(d, step(Key.PAGE_DOWN, c).select)
        assertEquals(root, step(Key.PAGE_UP, b).select)
        assertEquals(root, step(Key.HOME, c).select)
        assertEquals(d, step(Key.END, a).select)
    }

    @Test
    fun HierarchyKeys_LeftCollapsesAnOpenNodeThenSelectsTheParent() {
        val collapse = step(Key.LEFT, root)
        assertEquals(root, collapse.toggle)
        assertEquals(false, collapse.open)
        assertEquals(root, step(Key.LEFT, a).select)
        assertNull(step(Key.LEFT, root.also { open = emptySet() }).select)
    }

    @Test
    fun HierarchyKeys_RightExpandsAClosedNodeThenSelectsTheFirstChild() {
        open = emptySet()
        val expand = step(Key.RIGHT, root)
        assertEquals(root, expand.toggle)
        assertEquals(true, expand.open)
        open = setOf(root)
        assertEquals(a, step(Key.RIGHT, root).select)
        assertNull(step(Key.RIGHT, a).select)
    }

    @Test
    fun HierarchyKeys_NoRowsDoNothing() {
        val none = HierarchyKeyNavigation.step(Key.DOWN, emptyList(), null, { false }, 5)
        assertNull(none.select)
        assertNull(none.toggle)
    }

    @Test
    fun HierarchyKeys_ScrollOnlyWhenTheRowLeavesTheView() {
        assertNull(HierarchyKeyNavigation.scrollAlign(120f, 140f, 100f, 400f))
        assertEquals(0f, HierarchyKeyNavigation.scrollAlign(80f, 100f, 100f, 400f))
        assertEquals(1f, HierarchyKeyNavigation.scrollAlign(390f, 410f, 100f, 400f))
    }

    @Test
    fun HierarchyKeys_LeftOnACollapsedTopLevelLeafDoesNothing() {
        val step = step(Key.LEFT, c)
        assertNull(step.select)
        assertNull(step.toggle)
    }
}
