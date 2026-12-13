package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.getComponent

/** Turns a picking-buffer id into the object the editor selects. */
object PickResolver {

    fun findByUid(root: GameObject, uid: Int): GameObject? {
        if (uid < 0) return null
        root.children.forEach { child ->
            if (child.uId == uid) return child
            findByUid(child, uid)?.let { return it }
        }
        return null
    }

    fun selectionTarget(hit: GameObject, current: GameObject?): GameObject {
        val chain = ancestorChain(hit) // outermost first, hit last
        val index = current?.let { chain.indexOf(it) } ?: -1
        if (index >= 0) return chain[minOf(index + 1, chain.lastIndex)]
        return chain.firstOrNull { it.getComponent<PrefabInstance>() != null }
            ?: physicsRoot(hit, chain)
            ?: hit
    }

    /** Nearest ancestor with a [RigidBody3D] when [hit] has none itself; [chain] is outermost first. */
    private fun physicsRoot(hit: GameObject, chain: List<GameObject>): GameObject? {
        if (hit.getComponent<RigidBody3D>() != null) return null
        return chain.dropLast(1).lastOrNull { it.getComponent<RigidBody3D>() != null }
    }

    fun resolve(scene: Scene, uid: Int, current: GameObject?): GameObject? =
        findByUid(scene, uid)?.let(::pickable)?.let { selectionTarget(it, current) }

    /**
     * What a click on [hit] stands for: [hit] itself, or, inside a runtime-only subtree (terrain scatter), the saved
     * object that owns that subtree.
     */
    fun pickable(hit: GameObject): GameObject? {
        var target: GameObject? = hit
        var node: GameObject? = hit
        while (node != null && node !is Scene) {
            if (node.isRuntimeOnly) target = node.parent
            node = node.parent
        }
        return target?.takeIf { it !is Scene }
    }

    private fun ancestorChain(hit: GameObject): List<GameObject> {
        return (listOf(hit) + hit.ancestors()).asReversed()
    }
}
