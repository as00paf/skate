package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.editor.commands.animation.ControllerAction
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimatorMaskDef
import com.pafoid.skate.engine.animation.graph.ControllerProblem
import com.pafoid.skate.engine.animation.graph.LayerBlend
import com.pafoid.skate.engine.animation.graph.LayerDef
import com.pafoid.skate.engine.animation.graph.StateDef

/**
 * Layer edits of the Animator window (`LayerDef`): add, remove, rename and reorder layers and set their mask, blend
 * mode and weight.
 */
class ControllerLayerEdits(private val controller: AnimatorWindowController) {

    fun layers(): List<LayerDef> = controller.fullAsset?.layers ?: emptyList()

    /**
     * Adds "New Layer" (or a free variant) at the top of the stack, with one motionless state, [OFF_STATE]: the layer
     * stays off until it gets states with clips and transitions into them.
     */
    fun add(base: String = "New Layer"): String? {
        val taken = layers().map { it.name }.toSet()
        var name = base
        var n = 2
        while (name in taken) name = "$base $n".also { n++ }
        val layer = LayerDef(name = name, defaultState = OFF_STATE, states = listOf(StateDef(OFF_STATE, "")))
        return if (controller.editFull(ControllerAction.ADD_LAYER) { it.copy(layers = it.layers + layer) }) name else null
    }

    fun remove(name: String): Boolean {
        val ok = controller.editFull(ControllerAction.REMOVE_LAYER) { a ->
            if (a.layers.none { it.name == name }) a
            else a.copy(layers = a.layers.filterNot { it.name == name }, layout = LayerGraphs.renamedLayout(a.layout, name, null))
        }
        if (ok) controller.layerRenamed(name, null)
        return ok
    }

    fun rename(old: String, new: String): Boolean {
        val trimmed = new.trim()
        if (trimmed == old) return false
        val ok = controller.editFull(ControllerAction.SET_LAYER) { a ->
            a.withLayer(old) { it.copy(name = trimmed) }.let { it.copy(layout = LayerGraphs.renamedLayout(it.layout, old, trimmed)) }
        }
        if (ok) controller.layerRenamed(old, trimmed)
        return ok
    }

    fun setMask(name: String, mask: AnimatorMaskDef): Boolean = update(name) { it.copy(mask = mask) }

    fun setBlend(name: String, blend: LayerBlend): Boolean = update(name) { it.copy(blend = blend) }

    fun setWeight(name: String, weight: Float): Boolean =
        update(name) { it.copy(weight = if (weight.isNaN()) it.weight else weight.coerceIn(0f, 1f)) }

    fun move(name: String, by: Int): Boolean = controller.editFull(ControllerAction.MOVE_LAYER) { a ->
        val from = a.layers.indexOfFirst { it.name == name }
        val to = from + by
        if (from < 0 || to !in a.layers.indices) a
        else a.copy(layers = a.layers.toMutableList().apply { add(to, removeAt(from)) })
    }

    private fun update(name: String, change: (LayerDef) -> LayerDef): Boolean =
        controller.editFull(ControllerAction.SET_LAYER) { a -> a.withLayer(name, change) }

    private fun AnimationControllerAsset.withLayer(name: String, change: (LayerDef) -> LayerDef): AnimationControllerAsset {
        if (layers.none { it.name == name }) ControllerProblem.UNKNOWN_LAYER.refuse(name)
        return copy(layers = layers.map { if (it.name == name) change(it) else it })
    }

    companion object {
        const val OFF_STATE = "Off"
    }
}
