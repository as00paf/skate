package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.ComponentQuery
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SwitchOffs

/** False when this object or any ancestor is disabled; only active objects are simulated. */
internal fun GameObject.isActiveInHierarchy(): Boolean {
    var node: GameObject? = this
    while (node != null) {
        if (!node.isEnabled) return false
        node = node.parent
    }
    return true
}

/** When this object or an ancestor was last switched off, in [SwitchOffs] numbers. */
internal fun GameObject.switchedOffInHierarchyAt(): Long {
    var latest = 0L
    var node: GameObject? = this
    while (node != null) {
        latest = maxOf(latest, node.switchedOffAt)
        node = node.parent
    }
    return latest
}

/** The matches of [query] that are active in the hierarchy. */
internal class ActiveQuery(private val query: ComponentQuery) {
    val entities: List<GameObject> get() = query.entities.filter { it.isActiveInHierarchy() }

    inline fun forEach(action: (GameObject) -> Unit) = query.forEach { if (it.isActiveInHierarchy()) action(it) }
}
