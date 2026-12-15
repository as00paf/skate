package com.pafoid.skate.engine.gameplay

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DebugDrawSettingsTest {
    private val saved = DebugDrawSettings.enabled
    private val lines = DebugLines { _, _, _ -> }

    @AfterEach
    fun restore() {
        DebugDrawSettings.enabled = saved
    }

    @Test
    fun onByDefault_theSinkIsKept() {
        assertTrue(saved, "debug drawing is on unless a platform turns it off")
        DebugDrawSettings.enabled = true
        assertSame(lines, DebugDrawSettings.sink(lines))
    }

    @Test
    fun off_givesNoSink() {
        DebugDrawSettings.enabled = false
        assertNull(DebugDrawSettings.sink(lines))
    }
}
