package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.render.rhi.IntRect
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class GameViewTest {

    @Test
    fun presentRect_CoversTheNewFramebufferSize() {
        assertEquals(IntRect(0, 0, 2560, 1440), GameView.presentRect(2560, 1440, IntRect(0, 0, 0, 0)))
    }

    @Test
    fun presentRect_KeepsThePreviousRectWhileTheSizeMatches() {
        val previous = IntRect(0, 0, 1920, 1080)

        assertSame(previous, GameView.presentRect(1920, 1080, previous))
    }
}
