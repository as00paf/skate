package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.getComponent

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
        val chain = ancestorChain(hit)
        val index = current?.let { chain.indexOf(it) } ?: -1
        if (index >= 0) return chain[minOf(index + 1, chain.lastIndex)]
        return chain.firstOrNull { it.getComponent<PrefabInstance>() != null }
            ?: physicsRoot(hit, chain)
            ?: hit
    }

    fun dropTarget(hit: GameObject, selected: GameObject?): GameObject =
        selected?.takeIf { it in ancestorChain(hit) } ?: selectionTarget(hit, null)

    private fun physicsRoot(hit: GameObject, chain: List<GameObject>): GameObject? {
        if (hit.getComponent<RigidBody3D>() != null) return null
        return chain.dropLast(1).lastOrNull { it.getComponent<RigidBody3D>() != null }
    }

    fun resolve(scene: Scene, uid: Int, current: GameObject?): GameObject? =
        findByUid(scene, uid)?.let(::pickable)?.let { selectionTarget(it, current) }

    fun isLocked(go: GameObject): Boolean = go.isLocked || go.ancestors().any { it.isLocked }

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
