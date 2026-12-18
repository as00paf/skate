package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Pointer hit-testing follows a root moved by the safe area and the aspect bounds. */
class UiSafeAreaHitTest {

    private val layout = UiLayoutSystem(screen = { UiScreenSize(0, 0) })
    private val input = UiInputSystem { UiInputFrame() }

    private fun press(x: Float, y: Float) = UiInputFrame(x, y, pointerDown = true, pointerPressed = true)
    private fun release(x: Float, y: Float) = UiInputFrame(x, y, pointerReleased = true)

    private fun canvasWithCornerButton(
        onClick: () -> Unit,
        configure: UICanvasComponent.() -> Unit = {},
    ): Pair<GameObject, UIButtonComponent> {
        val c = GameObject("Canvas").apply {
            addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL).apply(configure))
        }
        val b = UIButtonComponent().also { it.onClick = onClick }
        c.addChild(GameObject("b").apply {
            addComponent(UIElementComponent().placed(0f, 0f, 0f, 0f, 200f, 100f))
            addComponent(b)
        })
        return c to b
    }

    @Test
    fun AButtonInTheTopLeftCorner_IsHitWhereTheSafeAreaMovedIt() {
        var clicks = 0
        val (c, b) = canvasWithCornerButton({ clicks++ })
        layout.layoutCanvas(c, UiScreenSize(1000, 500, UiInsets(left = 120, top = 40)))

        input.process(listOf(c), UiInputFrame(60f, 20f))
        assertFalse(b.hovered, "the notch area holds no button")
        input.process(listOf(c), press(130f, 50f))
        input.process(listOf(c), release(130f, 50f))
        assertEquals(1, clicks)
        input.process(listOf(c), UiInputFrame(310f, 130f))
        assertTrue(b.hovered, "the far corner of the moved button")
    }

    @Test
    fun HitTesting_FollowsTheRoot_InScaledCanvasUnits() {
        var clicks = 0
        val (c, _) = canvasWithCornerButton({ clicks++ }) {
            scaleMode = UiScaleMode.SCALE_WITH_SCREEN
            referenceWidth = 1000f
            referenceHeight = 500f
            screenMatch = UiScreenMatch.EXPAND
            maxAspect = 2f
        }
        // 3000 x 1000 bounded to 2:1: a 2000 x 1000 root from x = 500, scale 2, the button spans 500..900 x 0..200 px
        layout.layoutCanvas(c, UiScreenSize(3000, 1000))
        input.process(listOf(c), press(450f, 100f))
        input.process(listOf(c), release(450f, 100f))
        assertEquals(0, clicks)
        input.process(listOf(c), press(890f, 190f))
        input.process(listOf(c), release(890f, 190f))
        assertEquals(1, clicks)
    }
}
