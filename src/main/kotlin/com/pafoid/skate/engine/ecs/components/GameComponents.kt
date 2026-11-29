package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.KSerializer
import kotlinx.serialization.modules.PolymorphicModuleBuilder
import kotlinx.serialization.serializer
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KClass

/**
 * Components a game defines outside `engine/` (the skater's state, GPL-40e), registered by the game at startup so
 * scenes and prefabs save and load them like engine components. The engine cannot name them (engine/game layering),
 * so the `Serializer` adds every registered one to its polymorphic `Component` module, and rebuilds it when this
 * registry changes ([version]). Registering the same class again does nothing.
 */
object GameComponents {

    class Entry<T : Component>(val type: KClass<T>, val serializer: KSerializer<T>, val create: () -> T) {
        internal fun addTo(builder: PolymorphicModuleBuilder<Component>) = builder.subclass(type, serializer)
    }

    private val entries = CopyOnWriteArrayList<Entry<*>>()

    /** Grows by one on each new registration. */
    @Volatile
    var version: Int = 0
        private set

    val all: List<Entry<*>> get() = entries

    @Synchronized
    fun <T : Component> register(type: KClass<T>, serializer: KSerializer<T>, create: () -> T) {
        if (entries.any { it.type == type }) return
        entries += Entry(type, serializer, create)
        version++
    }

    inline fun <reified T : Component> register(noinline create: () -> T) = register(T::class, serializer<T>(), create)

    fun isRegistered(type: KClass<out Component>) = entries.any { it.type == type }

    /** Removes [type] again (tests that register a component of their own). */
    @Synchronized
    internal fun unregister(type: KClass<out Component>) {
        if (entries.removeIf { it.type == type }) version++
    }
}
