package com.pafoid.skate.engine

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.SceneComponent
import kotlin.reflect.KClass

/** Every descendant, depth first, each before its own children. One list: renderers call it every frame. */
fun GameObject.getAllChildren(): List<GameObject> = ArrayList<GameObject>().also { addDescendants(this, it) }

private fun addDescendants(go: GameObject, out: MutableList<GameObject>) {
    val children = go.children
    for (i in children.indices) {
        val child = children[i]
        out.add(child)
        addDescendants(child, out)
    }
}

/** The first [T]; no allocation (called many times a frame). */
inline fun <reified T : Component> GameObject.getComponent(): T? {
    val components = components
    for (i in components.indices) {
        val c = components[i]
        if (c is T) return c
    }
    return null
}

/** The first [T] of an object that must have one: throws [IllegalStateException] naming the object when it has none. */
inline fun <reified T : Component> GameObject.requireComponent(): T =
    checkNotNull(getComponent<T>()) { "'$name' has no ${T::class.simpleName}" }

/** Each descendant's [T]s, in [getAllChildren] order. */
inline fun <reified T : Component> GameObject.getAllComponents(): List<T> {
    val out = ArrayList<T>()
    for (go in getAllChildren()) {
        val components = go.components
        for (i in components.indices) {
            val c = components[i]
            if (c is T) out.add(c)
        }
    }
    return out
}

inline fun <reified T : Component> GameObject.addComponent(component: T): GameObject = addComponent(T::class, component)

fun <T : Component> GameObject.removeComponent(componentClass: KClass<T>) {
    assertSceneMutationOnMainThread("removeComponent")
    removeComponentsIf { componentClass.isInstance(it) }
}

inline fun <reified T : Component> GameObject.removeComponent() = removeComponent(T::class)

fun GameObject.removeComponent(cmp: Component): Boolean {
    assertSceneMutationOnMainThread("removeComponent")
    return removeComponentsIf { it === cmp }
}

/** Adds [component] as-is (no replacement, no init) at [index], or last by default, and notifies queries. */
fun GameObject.attachComponent(component: Component, index: Int = -1) {
    assertSceneMutationOnMainThread("attachComponent")
    insertComponent(component, index)
}

inline fun <reified T> GameObject.hasComponent(): Boolean {
    return components.filterIsInstance<T>().isNotEmpty()
}

/**
 * Adds [component] in place of every [componentClass] the object has. A value typed only as [Component] or
 * [SceneComponent] takes the place of its own type, so it never wipes the object's other components.
 */
fun <T : Component> GameObject.addComponent(componentClass: KClass<T>, component: T): GameObject {
    if ((this is Scene && component !is SceneComponent) ||
        (this !is Scene && component is SceneComponent)
    ) {
        println("Could not add component ${componentClass.simpleName} to $this gameObject")
        return this
    }

    assertSceneMutationOnMainThread("addComponent")
    val anyComponent = componentClass == Component::class || componentClass == SceneComponent::class
    val replaced = if (anyComponent) component::class else componentClass
    removeComponentsIf { replaced.isInstance(it) }
    component.generateId()
    insertComponent(component)
    component.init(this)
    return this
}

fun String.fileExtension(): String {
    return this.substring(this.lastIndexOf('.') + 1)
}
