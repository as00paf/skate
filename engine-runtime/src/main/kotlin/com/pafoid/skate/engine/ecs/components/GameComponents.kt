package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.KSerializer
import kotlinx.serialization.modules.PolymorphicModuleBuilder
import kotlinx.serialization.serializer
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KClass
import com.pafoid.skate.engine.gameplay.BuiltInFeatures

/**
 * The engine cannot name game-defined components (engine/game layering), so the `Serializer` adds every registered one
 * to its polymorphic `Component` module, and rebuilds it when this registry changes ([version]).
 */
object GameComponents {

    class Entry<T : Component>(val type: KClass<T>, val serializer: KSerializer<T>, val create: () -> T) {
        internal fun addTo(builder: PolymorphicModuleBuilder<Component>) = builder.subclass(type, serializer)
    }

    private val entries = CopyOnWriteArrayList<Entry<*>>()

    @Volatile
    var version: Int = 0
        get() {
            BuiltInFeatures.register()
            return field
        }
        private set

    val all: List<Entry<*>> get() = entries.also { BuiltInFeatures.register() }

    @Synchronized
    fun <T : Component> register(type: KClass<T>, serializer: KSerializer<T>, create: () -> T) {
        if (entries.any { it.type == type }) return
        entries += Entry(type, serializer, create)
        version++
    }

    inline fun <reified T : Component> register(noinline create: () -> T) = register(T::class, serializer<T>(), create)

    fun isRegistered(type: KClass<out Component>): Boolean {
        BuiltInFeatures.register()
        return entries.any { it.type == type }
    }

    @Synchronized
    internal fun unregister(type: KClass<out Component>) {
        if (entries.removeIf { it.type == type }) version++
    }
}
