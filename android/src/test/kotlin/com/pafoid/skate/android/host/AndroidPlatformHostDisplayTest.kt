package com.pafoid.skate.android.host

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiDisplay
import com.pafoid.skate.engine.ui.UiInsets
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiRectF
import com.pafoid.skate.engine.ui.UiScaleMode
import com.pafoid.skate.engine.ui.UiScreenSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The safe area and density the activity reports reach the engine's UI screen source (`Engine.uiDisplay`). */
class AndroidPlatformHostDisplayTest {
    private val host = AndroidPlatformHost(AndroidPlatformHostTest.FakeEgl())
    private val engine = Engine()

    @Test
    fun valuesReportedBeforeTheEngineExists_reachItsDisplayWhenTheGameHandsItOver() {
        host.safeArea = UiInsets(left = 120, top = 40)
        host.dpiScale = 2.75f
        host.display = engine.uiDisplay
        assertEquals(UiInsets(left = 120, top = 40), engine.uiDisplay.safeArea)
        assertEquals(2.75f, engine.uiDisplay.dpiScale)
    }

    @Test
    fun laterChanges_areWrittenThrough() {
        host.display = engine.uiDisplay
        host.safeArea = UiInsets(right = 90, bottom = 24)
        host.dpiScale = 3f
        assertEquals(UiInsets(right = 90, bottom = 24), engine.uiDisplay.safeArea)
        assertEquals(3f, engine.uiDisplay.dpiScale)
    }

    @Test
    fun theInsets_keepACornerAnchoredElementClearOfTheCutout() {
        host.display = engine.uiDisplay
        host.safeArea = UiInsets(left = 120, top = 40)
        val layout = UiLayoutSystem(screen = { UiScreenSize(0, 0) })
        val canvas = GameObject("Canvas").apply {
            addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL))
        }
        val corner = GameObject("corner").apply {
            addComponent(UIElementComponent().placed(0f, 0f, 0f, 0f, 200f, 100f))
        }
        canvas.addChild(corner)
        // The engine's screen source: the framebuffer size with the display's safe area (Engine.kt)
        layout.layoutCanvas(canvas, UiScreenSize(1000, 500, engine.uiDisplay.safeArea))
        assertEquals(UiRectF(120f, 40f, 200f, 100f), corner.getComponent<UIElementComponent>()!!.rect)
    }

    @Test
    fun release_forgetsTheDisplay_soAClosedGameHearsNoMoreChanges() {
        val display = UiDisplay()
        host.display = display
        host.attach()
        host.release()
        assertNull(host.display)
        host.safeArea = UiInsets(top = 50)
        assertEquals(UiInsets.NONE, display.safeArea)
    }
}
