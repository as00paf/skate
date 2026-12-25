package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.events.LoadingEvent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import imgui.ImGui
import imgui.flag.ImGuiKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class LoadingScreenCancelTest {
    @Test
    fun LoadingScreen_CancelsOnEscapeOnly_NotWhileItWaitsToShow() = ImGuiTestHarness.use {
        val events = EventSystem(LoggerService().also { it.consoleSink = { _, _ -> } })
        var now = 0L
        var cancelled = 0
        val screen = LoadingScreen(events, keyStrings(mutableListOf())) { now }
        events.publish(LoadingEvent.Started("loading.export.title", cancel = {
            cancelled++
            events.publish(LoadingEvent.Finished)
        }))

        repeat(3) { ImGuiTestHarness.frame(screen::render) }
        assertEquals(0, cancelled, "before the overlay shows")
        now = 1_000L
        repeat(3) { ImGuiTestHarness.frame(screen::render) }
        assertEquals(0, cancelled, "while the overlay shows")

        ImGui.getIO().addKeyEvent(ImGuiKey.Escape, true)
        repeat(3) { ImGuiTestHarness.frame(screen::render) }
        assertEquals(1, cancelled)
    }
}
