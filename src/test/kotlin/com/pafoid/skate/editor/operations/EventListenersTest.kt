package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.events.VcsCommitted
import com.pafoid.skate.engine.core.EventSystem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EventListenersTest {
    @Test
    fun Close_StopsEveryListener_AndTheyCanStartAgain() {
        val events = EventSystem()
        val listeners = EventListeners(events)
        val heard = mutableListOf<String>()
        fun start() = listeners.listen<VcsCommitted> { heard += it.commitId }

        start()
        events.publish(VcsCommitted("a"))
        listeners.close()
        events.publish(VcsCommitted("b"))
        start()
        events.publish(VcsCommitted("c"))

        assertEquals(listOf("a", "c"), heard)
    }
}
