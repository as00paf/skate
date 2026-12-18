package com.pafoid.skate.engine.input

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CursorCaptureTest {

    private val capture = CursorCapture()

    private fun frame(wanted: Boolean = true, esc: Boolean = false, click: Boolean = false) =
        capture.update(wanted, esc, click)

    @Test
    fun Wanted_CapturesOnce() {
        assertEquals(CursorMode.CAPTURED, frame())
        assertTrue(capture.captured)
        assertNull(frame(), "already captured: nothing to apply")
    }

    @Test
    fun Escape_Releases_AndOnlyAClickInTheViewRecaptures() {
        frame()
        assertEquals(CursorMode.NORMAL, frame(esc = true))
        assertFalse(capture.captured)
        assertNull(frame(), "released by Esc: stays released")
        assertNull(frame(esc = true))
        assertEquals(CursorMode.CAPTURED, frame(click = true))
        assertTrue(capture.captured)
    }

    @Test
    fun NotWanted_Releases_AndTheNextWantedCapturesWithoutAClick() {
        frame()
        frame(esc = true)
        assertNull(frame(wanted = false), "already released")
        assertEquals(CursorMode.CAPTURED, frame(), "Resume or the next Play captures again")
        assertEquals(CursorMode.NORMAL, frame(wanted = false))
        assertFalse(capture.captured)
    }

    @Test
    fun NeverReleasesACursorItDidNotCapture() {
        assertNull(frame(wanted = false))
        assertNull(frame(wanted = false, esc = true))
    }

    @Test
    fun Disabled_NeverCaptures_AndReleasesItsCapture() {
        frame()
        capture.enabled = false
        assertEquals(CursorMode.NORMAL, frame())
        assertNull(frame(click = true))
        capture.enabled = true
        assertEquals(CursorMode.CAPTURED, frame())
    }
}
