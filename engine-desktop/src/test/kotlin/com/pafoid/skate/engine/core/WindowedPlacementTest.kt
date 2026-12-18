package com.pafoid.skate.engine.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WindowedPlacementTest {
    private val work = ScreenRect(0, 0, 1920, 1152)

    @Test
    fun ProjectSize_IsKept_AndCentredInTheWorkArea() {
        assertEquals(ScreenRect(320, 216, 1280, 720), WindowedPlacement.place(work, 1280, 720))
    }

    @Test
    fun TheFrame_IsCentredWithTheClient() {
        val placed = WindowedPlacement.place(work, 1280, 720, FrameInsets(8, 31, 8, 8))
        // outer 1296 x 759 centred: (312, 196), client inside the frame
        assertEquals(ScreenRect(320, 227, 1280, 720), placed)
    }

    @Test
    fun ASizeLargerThanTheWorkArea_ShrinksSoTheFrameFits() {
        val frame = FrameInsets(8, 31, 8, 8)
        val placed = WindowedPlacement.place(work, 1920, 1200, frame)
        assertEquals(ScreenRect(8, 31, 1904, 1113), placed)
        assertEquals(work.width, placed.width + frame.left + frame.right)
        assertEquals(work.height, placed.height + frame.top + frame.bottom)
    }

    @Test
    fun ASecondMonitorsWorkArea_IsRespected() {
        val second = ScreenRect(1920, -200, 2560, 1400)
        assertEquals(ScreenRect(1920 + 640, -200 + 340, 1280, 720), WindowedPlacement.place(second, 1280, 720))
    }

    @Test
    fun Contains_IncludesTheEdges() {
        val r = ScreenRect(10, 20, 100, 50)
        assertEquals(true, r.contains(10, 20))
        assertEquals(true, r.contains(110, 70))
        assertEquals(false, r.contains(111, 70))
        assertEquals(false, r.contains(9, 30))
    }
}
