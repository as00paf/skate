package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.ecs.components.Component

/**
 * A reference to a [GameObject] that survives the object being replaced by one with the same [guid] (ECS-34): a
 * prefab instance rebuild (Revert, Apply, prefab save, scene open) gives its children new objects with the same guids.
 *
 * [get] returns the object it last saw while that object is still in the tree it was taken from; otherwise it looks
 * the guid up in that tree. When nothing has the guid (the object was deleted), it returns the last object seen, so a
 * holder behaves as with a plain reference.
 */
class GameObjectRef(target: GameObject) {
    val guid: String = target.guid
    private val root: GameObject = target.topmost()
    private var cached: GameObject = target

    fun get(): GameObject {
        if (cached.guid == guid && cached.topmost() === root) return cached
        return root.findByGuid(guid)?.also { cached = it } ?: cached
    }

    private companion object {
        fun GameObject.topmost(): GameObject = generateSequence(this) { it.parent }.last()

        fun GameObject.findByGuid(guid: String): GameObject? {
            if (this.guid == guid) return this
            for (child in children) child.findByGuid(guid)?.let { return it }
            return null
        }
    }
}

/**
 * A reference to a [Component] that survives its owner being rebuilt (ECS-34). The component is found again on the
 * owner (through [GameObjectRef]) by its exact class and its position among the owner's components of that class.
 * A component not attached to an object yet is held as a plain reference.
 */
class ComponentRef<T : Component>(target: T) {
    private val owner: GameObjectRef? = target.gameObject?.let(::GameObjectRef)
    private val type: Class<out Component> = target.javaClass
    private val ordinal: Int = target.gameObject?.components?.filter { it.javaClass == type }?.indexOfFirst { it === target } ?: -1
    private var cached: T = target

    fun get(): T {
        val go = owner?.get() ?: return cached
        if (cached.gameObject === go && go.components.any { it === cached }) return cached
        @Suppress("UNCHECKED_CAST")
        val found = go.components.filter { it.javaClass == type }.getOrNull(ordinal) as T?
        return found?.also { cached = it } ?: cached
    }
}
