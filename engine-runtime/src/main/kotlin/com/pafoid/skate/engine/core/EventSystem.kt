package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.events.Event
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KClass

/**
 * Thread-safe publish/subscribe. Subscriber lists are copy-on-write, so listeners may
 * (un)subscribe during a publish; handler exceptions are logged and never break publishing.
 */
class EventSystem(private val logger: LoggerService = LoggerService()) {

    private val listeners = ConcurrentHashMap<KClass<out Event>, CopyOnWriteArrayList<ListenerEntry>>()

    private class ListenerEntry(
        val original: Any,
        val listener: (Event) -> Unit,
    )

    fun <T : Event> subscribe(eventType: KClass<T>, listener: (T) -> Unit) {
        val entry = ListenerEntry(
            original = listener,
            listener = { event -> @Suppress("UNCHECKED_CAST") listener(event as T) },
        )
        listeners.computeIfAbsent(eventType) { CopyOnWriteArrayList() }.add(entry)
    }

    fun publish(event: Event) {
        val eventClass = event::class
        val eventListeners = listeners[eventClass] ?: return

        // Iterating a copy-on-write snapshot allows (un)subscribing from within a listener
        for (entry in eventListeners) {
            try {
                entry.listener(event)
            } catch (e: Exception) {
                logger.logError("Event listener error for ${eventClass.simpleName}", e)
            }
        }
    }

    /** Removes [listener], compared by identity. */
    fun <T : Event> unsubscribe(eventType: KClass<T>, listener: (T) -> Unit): Boolean =
        listeners[eventType]?.removeIf { it.original === listener } ?: false

    fun clearAllListeners() {
        listeners.clear()
    }

    fun destroy() {
        clearAllListeners()
    }

    inline fun <reified T : Event> subscribe(noinline listener: (T) -> Unit) {
        subscribe(T::class, listener)
    }
}
