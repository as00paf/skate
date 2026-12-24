package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f

class DuplicateRepeat {
    data class Step(val offset: Vector3f, val rotation: Vector3f)

    private val sourceOf = HashMap<GameObject, GameObject>()

    fun record(originals: List<GameObject>, copies: List<GameObject>) {
        sourceOf.clear()
        if (originals.size != copies.size) return
        originals.zip(copies).forEach { (original, copy) -> if (original !== copy) sourceOf[copy] = original }
    }

    fun clear() = sourceOf.clear()

    fun stepsFor(targets: List<GameObject>): List<Step>? {
        val steps = targets.map(::stepOf)
        return if (steps.isEmpty() || steps.any { it == null }) null else steps.filterNotNull()
    }

    private fun stepOf(copy: GameObject): Step? {
        val original = sourceOf[copy]?.takeIf { it.parent === copy.parent && it.parent != null }
        val from = original?.getComponent<Transform>()
        val to = copy.getComponent<Transform>()
        if (from == null || to == null) return null
        return Step(Vector3f(to.translation).sub(from.translation), Vector3f(to.rotation).sub(from.rotation))
    }
}
