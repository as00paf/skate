package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.ComponentQuery
import com.pafoid.skate.engine.ecs.GameObject

/** False when this object or any ancestor is disabled; only active objects are simulated. */
internal fun GameObject.isActiveInHierarchy(): Boolean {
    var node: GameObject? = this
    while (node != null) {
        if (!node.isEnabled) return false
        node = node.parent
    }
    return true
}

/** The matches of [query] that are active in the hierarchy. */
internal class ActiveQuery(private val query: ComponentQuery) {
    val entities: List<GameObject> get() = query.entities.filter { it.isActiveInHierarchy() }

    inline fun forEach(action: (GameObject) -> Unit) = query.forEach { if (it.isActiveInHierarchy()) action(it) }
}
