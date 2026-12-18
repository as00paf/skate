package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.render.rhi.IntRect
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GameViewTest {
    private val wide = 16f / 9f

    @Test
    fun presentRect_CoversTheNewFramebufferSize() {
        assertEquals(IntRect(0, 0, 2560, 1440), GameView.presentRect(2560, 1440, IntRect(0, 0, 0, 0)))
    }

    @Test
    fun presentRect_KeepsThePreviousRectWhileTheSizeMatches() {
        val previous = IntRect(0, 0, 1920, 1080)

        assertSame(previous, GameView.presentRect(1920, 1080, previous))
    }

    @Test
    fun letterbox_Adaptive_IsTheWholeWindow() {
        assertEquals(IntRect(0, 0, 2560, 1080), GameView.letterbox(2560, 1080, 0f))
    }

    @Test
    fun letterbox_16x9InA21x9Window_PillarboxesInTheMiddle() {
        // 2560x1080 is 21:9: a 1080-high 16:9 rect is 1920 wide, 320 px of bar on each side
        assertEquals(IntRect(320, 0, 1920, 1080), GameView.letterbox(2560, 1080, wide))
    }

    @Test
    fun letterbox_16x9InA4x3Window_LetterboxesTopAndBottom() {
        assertEquals(IntRect(0, 96, 1024, 576), GameView.letterbox(1024, 768, wide))
    }

    @Test
    fun letterbox_TheExactRatio_FillsTheWindow() {
        assertEquals(IntRect(0, 0, 1920, 1080), GameView.letterbox(1920, 1080, wide))
    }

    @Test
    fun letterbox_PortraitAndExtremeWindows_StayInsideAndAtLeastOnePixel() {
        assertEquals(IntRect(0, 788, 1080, 608), GameView.letterbox(1080, 2184, wide))
        assertEquals(IntRect(0, 499, 1, 1), GameView.letterbox(1, 1000, 100f))
        assertEquals(IntRect(0, 0, 0, 0), GameView.letterbox(0, 0, wide))
    }

    @Test
    fun Letterbox_PointerRectIsTheSameRectFromTheTop_AndIsCachedWhileTheSizeHolds() {
        val box = GameView.Letterbox(wide)

        box.update(1024, 769)
        // 769 - 576 = 193 px of bars: 96 below (bottom-left rect), so 97 above in pointer space
        assertEquals(IntRect(0, 96, 1024, 576), box.rect)
        assertEquals(ViewRect(0f, 97f, 1024f, 576f), box.pointerRect)
        assertFalse(box.fillsArea)
        val rect = box.rect
        assertSame(rect, box.update(1024, 769).rect)
    }

    @Test
    fun Letterbox_Adaptive_FillsTheArea() {
        val box = GameView.Letterbox(0f).update(2560, 1080)

        assertTrue(box.fillsArea)
        assertEquals(ViewRect(0f, 0f, 2560f, 1080f), box.pointerRect)
    }
}
