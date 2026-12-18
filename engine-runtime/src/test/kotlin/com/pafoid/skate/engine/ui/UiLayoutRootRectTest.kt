package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A canvas lays its root out in the safe, aspect-bounded part of the screen. */
class UiLayoutRootRectTest {

    private val layout = UiLayoutSystem(screen = { UiScreenSize(0, 0) })

    private fun canvas(configure: UICanvasComponent.() -> Unit = {}) = GameObject("Canvas").apply {
        addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL).apply(configure))
    }

    /** A 100 x 50 element anchored and pivoted to the corner ([ax], [ay]). */
    private fun GameObject.corner(ax: Float, ay: Float): UIElementComponent {
        val e = UIElementComponent(
            anchorMinX = ax, anchorMinY = ay, anchorMaxX = ax, anchorMaxY = ay, pivotX = ax, pivotY = ay,
            width = 100f, height = 50f,
        )
        addChild(GameObject("corner").apply { addComponent(e) })
        return e
    }

    private fun GameObject.canvasComponent() = getComponent<UICanvasComponent>()!!

    @Test
    fun WithoutInsetsOrBounds_TheRootIsTheWholeScreen() {
        val c = canvas()
        val br = c.corner(1f, 1f)
        layout.layoutCanvas(c, UiScreenSize(1000, 500))
        assertEquals(UiRectF(0f, 0f, 1000f, 500f), c.canvasComponent().rootRect)
        assertEquals(UiRectF(900f, 450f, 100f, 50f), br.rect)
    }

    @Test
    fun CornerAnchoredElements_StayInsideTheSafeArea() {
        val c = canvas()
        val tl = c.corner(0f, 0f)
        val br = c.corner(1f, 1f)
        layout.layoutCanvas(c, UiScreenSize(1000, 500, UiInsets(left = 40, top = 10, right = 30, bottom = 20)))
        assertEquals(UiRectF(40f, 10f, 930f, 470f), c.canvasComponent().rootRect)
        assertEquals(UiRectF(40f, 10f, 100f, 50f), tl.rect)
        assertEquals(UiRectF(1000f - 30f - 100f, 500f - 20f - 50f, 100f, 50f), br.rect)
    }

    @Test
    fun UseSafeAreaOff_IgnoresTheInsets() {
        val c = canvas { useSafeArea = false }
        val tl = c.corner(0f, 0f)
        layout.layoutCanvas(c, UiScreenSize(1000, 500, UiInsets(left = 40, top = 10)))
        assertEquals(UiRectF(0f, 0f, 100f, 50f), tl.rect)
    }

    @Test
    fun MaxAspect_KeepsTheHudInsideACentredArea_OnUltrawide() {
        val c = canvas { maxAspect = 2f }
        val tl = c.corner(0f, 0f)
        val br = c.corner(1f, 1f)
        layout.layoutCanvas(c, UiScreenSize(3200, 900))
        assertEquals(UiRectF(700f, 0f, 1800f, 900f), c.canvasComponent().rootRect)
        assertEquals(700f, tl.rect.x)
        assertEquals(2500f, br.rect.right)
    }

    @Test
    fun TheRootRect_IsInCanvasUnits_WhenTheCanvasScales() {
        val c = canvas {
            scaleMode = UiScaleMode.SCALE_WITH_SCREEN
            referenceWidth = 1000f
            referenceHeight = 500f
            screenMatch = UiScreenMatch.EXPAND
        }
        val br = c.corner(1f, 1f)
        // 2000 x 1100 minus a 100 px bottom inset: a 2000 x 1000 area, so scale 2 and the reference fits exactly
        layout.layoutCanvas(c, UiScreenSize(2000, 1100, UiInsets(bottom = 100)))
        val cc = c.canvasComponent()
        assertEquals(2f, cc.scale)
        assertEquals(UiRectF(0f, 0f, 1000f, 500f), cc.rootRect)
        assertEquals(1000f, cc.width)
        assertEquals(550f, cc.height)
        assertEquals(UiRectF(900f, 450f, 100f, 50f), br.rect)
    }

    @Test
    fun Expand_FitsAReferencePanel_OnAPortraitPhone() {
        val c = canvas {
            scaleMode = UiScaleMode.SCALE_WITH_SCREEN
            screenMatch = UiScreenMatch.EXPAND
        }
        val panel = UIElementComponent(
            anchorMinX = 0.5f, anchorMinY = 0.5f, anchorMaxX = 0.5f, anchorMaxY = 0.5f, pivotX = 0.5f, pivotY = 0.5f,
            width = 1920f, height = 1080f,
        )
        c.addChild(GameObject("panel").apply { addComponent(panel) })
        layout.layoutCanvas(c, UiScreenSize(1080, 2340, UiInsets(top = 90)))
        val root = c.canvasComponent().rootRect
        assertEquals(root.x, panel.rect.x, 0.01f)
        assertEquals(root.right, panel.rect.right, 0.01f)
    }

    @Test
    fun ARootElementOnTheCanvas_IsAnchoredInsideTheRootRect() {
        val c = canvas()
        val own = UIElementComponent().placed(0f, 0f, 0f, 0f, 200f, 100f)
        c.addComponent(own)
        layout.layoutCanvas(c, UiScreenSize(1000, 500, UiInsets(left = 50, top = 25)))
        assertEquals(UiRectF(50f, 25f, 200f, 100f), own.rect)
    }

    @Test
    fun ChangedInsetsOrBounds_ResolveTheCanvasAgain() {
        val c = canvas()
        val tl = c.corner(0f, 0f)
        layout.layoutCanvas(c, UiScreenSize(1000, 500))
        layout.layoutCanvas(c, UiScreenSize(1000, 500, UiInsets(left = 60)))
        assertEquals(60f, tl.rect.x)
        c.canvasComponent().maxAspect = 1f
        layout.layoutCanvas(c, UiScreenSize(1000, 500, UiInsets(left = 60)))
        assertEquals(60f + (940f - 500f) / 2f, tl.rect.x)
    }

    @Test
    fun ConstantPhysical_UsesTheDisplayDpiScale() {
        val display = UiDisplay().apply { dpiScale = 2f }
        val system = UiLayoutSystem(screen = { UiScreenSize(0, 0) }, dpiScale = { display.dpiScale })
        val c = canvas { scaleMode = UiScaleMode.CONSTANT_PHYSICAL }
        system.layoutCanvas(c, UiScreenSize(1000, 500))
        assertEquals(2f, c.canvasComponent().scale)
        assertEquals(UiRectF(0f, 0f, 500f, 250f), c.canvasComponent().rootRect)
    }

    @Test
    fun EditorParentRect_IsTheRootRect() {
        val c = canvas()
        val child = GameObject("child").apply { addComponent(UIElementComponent()) }
        c.addChild(child)
        layout.layoutCanvas(c, UiScreenSize(1000, 500, UiInsets(top = 30)))
        assertEquals(UiRectF(0f, 30f, 1000f, 470f), UiEditing.parentRect(child))
    }

    @Test
    fun EditorCreatedCanvases_Expand_WhileTheComponentDefaultStaysBlend() {
        assertEquals(UiScreenMatch.BLEND, UICanvasComponent().screenMatch)
        val created = UiFactory.create(UiKind.CANVAS).getComponent<UICanvasComponent>()!!
        assertEquals(UiScreenMatch.EXPAND, created.screenMatch)

        val added = UICanvasComponent()
        val go = GameObject("go").apply { addComponent(added) }
        UiRequirements.ensure(go, added)
        assertEquals(UiScreenMatch.EXPAND, added.screenMatch)

        val button = GameObject("button").apply { addComponent(UIButtonComponent()) }
        UiRequirements.ensure(button, button.getComponent<UIButtonComponent>())
        assertEquals(UiScreenMatch.EXPAND, button.getComponent<UICanvasComponent>()!!.screenMatch)
    }
}
