package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.ecs.GameObject
import kotlinx.serialization.Polymorphic
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.lang.reflect.Field
import java.util.concurrent.atomic.AtomicInteger

@Serializable
@Polymorphic
abstract class Component {

    /** Session id (ImGui ids, runtime lookups): assigned on [init], never saved, so files carry no session counters. */
    @Transient
    var uId = -1
    var enabled = true
    var name: String = this.javaClass.simpleName

    @Transient
    var gameObject: GameObject? = null

    open fun init(gameObject: GameObject) {
        this.gameObject = gameObject
        if (uId == -1) {
            uId = COMPONENT_ID_COUNTER.getAndIncrement()
        }
    }

    /**
     * Clears the state of a running game, as on a respawn. Never changes a saved property: the editor's "Reset to
     * Default" sets those from [ComponentRegistry.newLike].
     */
    open fun reset() {}

    fun generateId() {
        if (uId == -1) uId = COMPONENT_ID_COUNTER.getAndIncrement()
    }

    open fun destroy() {}

    /**
     * What scene files, prefabs and copies hold of this component: itself, a copy without the values that loading
     * fills in, or null when loading or a system adds it again.
     */
    open fun savedForm(): Component? = this
}

@Serializable
@Polymorphic
abstract class SceneComponent : Component()

/** Atomic: components are initialised on loader threads while the main thread creates others. */
private val COMPONENT_ID_COUNTER = AtomicInteger(0)

/** Cache for reflection results — avoids expensive Class.getDeclaredFields() per frame */
private val fieldCache = mutableMapOf<Class<*>, Array<Field>>()

fun getCachedFields(clazz: Class<*>): Array<Field> {
    return fieldCache.getOrPut(clazz) { clazz.declaredFields }
}
