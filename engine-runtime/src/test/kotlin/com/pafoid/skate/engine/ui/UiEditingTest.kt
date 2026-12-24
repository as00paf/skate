package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ComponentCategory
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UiEditingTest {
    private fun centered(): UIElementComponent =
        UIElementComponent().placed(0.5f, 0.5f, 0f, 0f, 100f, 50f).also { it.rect = UiRectF(450f, 475f, 100f, 50f) }

    @Test
    fun UiEditing_HitHandleDistinguishesCornersEdgesInteriorAndOutside() {
        val r = UiRectF(0f, 0f, 100f, 100f)
        assertEquals(UiHandle.NW, UiEditing.hitHandle(r, 1f, 2f, 4f))
        assertEquals(UiHandle.E, UiEditing.hitHandle(r, 100f, 50f, 4f))
        assertEquals(UiHandle.MOVE, UiEditing.hitHandle(r, 50f, 50f, 4f))
        assertNull(UiEditing.hitHandle(r, 200f, 50f, 4f))
    }

    @Test
    fun UiEditing_CanvasOfFindsTheEnclosingCanvas() {
        val canvas = UiFactory.create(UiKind.CANVAS)
        val panel = UiFactory.create(UiKind.PANEL).also { canvas.addChild(it) }
        val button = UiFactory.create(UiKind.BUTTON).also { panel.addChild(it) }
        assertEquals(canvas, UiEditing.canvasOf(button))
        assertNull(UiEditing.canvasOf(GameObject("Loose")))
    }

    @Test
    fun UiAnchorPreset_StretchFillsParentAndPointPresetsKeepSize() {
        val e = centered()
        UiAnchorPreset.TOP_RIGHT.apply(e)
        assertEquals(1f, e.anchorMinX)
        assertEquals(0f, e.anchorMinY)
        assertEquals(1f, e.pivotX)
        assertEquals(100f, e.width)
        UiAnchorPreset.STRETCH.apply(e)
        assertEquals(1f, e.anchorMaxY)
        assertEquals(0f, e.width + 0f)
    }

    @Test
    fun UiFactory_EveryKindBuildsAndOnlyCanvasHasNoElement() {
        UiKind.entries.forEach { kind ->
            val go = UiFactory.create(kind)
            assertTrue(UiFactory.isUi(go), kind.name)
            assertEquals(kind != UiKind.CANVAS, go.getComponent<UIElementComponent>() != null, kind.name)
        }
        assertEquals(UiFactory.DEFAULT_TEXT_KEY, UiFactory.create(UiKind.TEXT).requireComponent<UITextComponent>().key)
    }

    @Test
    fun UiFactory_BuiltTreeSurvivesSceneJsonRoundTrip() {
        val serializer = Serializer()
        val canvas = UiFactory.create(UiKind.CANVAS)
        canvas.addChild(UiFactory.create(UiKind.LIST))
        canvas.addChild(UiFactory.create(UiKind.SLIDER))
        val decoded = serializer.decode<GameObject>(serializer.encode(canvas))
        assertEquals(2, decoded.children.size)
        assertEquals(2, decoded.children[0].requireComponent<UIListComponent>().items.size)
        assertEquals(0.5f, decoded.children[1].requireComponent<UISliderComponent>().value)
    }

    @Test
    fun ComponentRegistry_UiComponentsAreRegisteredInUi_AndTheirFactoriesMakeThem() {
        val ui = ComponentRegistry.builtIn.filter { it.category == ComponentCategory.UI }
        assertTrue(UIButtonComponent::class in ui.map { it.type })
        ui.forEach { entry ->
            val c = requireNotNull(entry.create?.invoke()) { "${entry.type.simpleName} factory" }
            assertEquals(entry.type, c::class)
        }
    }
}
