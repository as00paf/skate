package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f

/**
 * Duplicate with offset: after Ctrl+D, moving (or turning) the copy and pressing Ctrl+D again makes the next copy the
 * same step further, like 3ds Max's or SketchUp's repeat. It remembers which object each copy of the last duplicate
 * came from; a duplicate of those copies repeats their step.
 */
class DuplicateRepeat {
    /** The move and turn from an original to its copy, in their parent's space. */
    data class Step(val offset: Vector3f, val rotation: Vector3f)

    private val sourceOf = HashMap<GameObject, GameObject>()

    /** Remembers that [copies] were made from [originals], in the same order. Forgets the earlier duplicate. */
    fun record(originals: List<GameObject>, copies: List<GameObject>) {
        sourceOf.clear()
        if (originals.size != copies.size) return
        originals.zip(copies).forEach { (original, copy) -> if (original !== copy) sourceOf[copy] = original }
    }

    fun clear() = sourceOf.clear()

    /**
     * The step for each of [targets] when every one is a copy from the last duplicate, still under the same parent as
     * its original; null otherwise (a plain duplicate).
     */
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
