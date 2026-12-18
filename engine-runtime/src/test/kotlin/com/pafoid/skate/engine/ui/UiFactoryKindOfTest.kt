package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.GameObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** UiFactory.kindOf names the game screen a root GameObject is, from the one marker list in UiFactory. */
class UiFactoryKindOfTest {

    @Test
    fun `kindOf names each marked screen that create makes`() {
        for (kind in listOf(UiKind.PAUSE_MENU, UiKind.INVENTORY_SCREEN, UiKind.CONTAINER_SCREEN)) {
            val root = UiFactory.create(kind)
            assertEquals(kind, UiFactory.kindOf(root), "kindOf(create($kind))")
            assertTrue(UiFactory.isScreen(root), "isScreen(create($kind))")
        }
    }

    @Test
    fun `the marked screens are the screens other than a bare canvas`() {
        assertEquals(UiFactory.SCREENS - UiKind.CANVAS, UiFactory.MARKED_SCREENS)
    }

    @Test
    fun `kindOf is null for a canvas, a widget and a plain object`() {
        for (kind in listOf(UiKind.CANVAS, UiKind.PANEL, UiKind.BUTTON, UiKind.MAP)) {
            val go = UiFactory.create(kind)
            assertNull(UiFactory.kindOf(go), "kindOf(create($kind))")
            assertFalse(UiFactory.isScreen(go))
        }
        assertNull(UiFactory.kindOf(GameObject("Plain")))
    }

    @Test
    fun `kindOf reads only the object itself, not its children`() {
        val parent = GameObject("Parent").apply { addChild(UiFactory.create(UiKind.PAUSE_MENU)) }
        assertNull(UiFactory.kindOf(parent))
    }
}
