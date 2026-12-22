package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.events.Event
import kotlin.reflect.KClass

class EventListeners(private val events: EventSystem) : AutoCloseable {
    private val removals = mutableListOf<() -> Unit>()

    fun <T : Event> listen(type: KClass<T>, listener: (T) -> Unit) {
        events.subscribe(type, listener)
        removals += { events.unsubscribe(type, listener) }
    }

    inline fun <reified T : Event> listen(noinline listener: (T) -> Unit) = listen(T::class, listener)

    override fun close() {
        removals.forEach { it() }
        removals.clear()
    }
}
