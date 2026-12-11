package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.editor.commands.animation.ControllerAction
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimatorMaskDef
import com.pafoid.skate.engine.animation.graph.LayerBlend
import com.pafoid.skate.engine.animation.graph.LayerDef
import com.pafoid.skate.engine.animation.graph.StateDef

/**
 * Layer edits of the Animator window (EDT-168, ANI-57 `LayerDef`): add, remove, rename and reorder layers and set
 * their mask, blend mode and weight. Each is one undo step through `ControllerEditCommand`; a refused edit (an empty
 * or duplicate name) adds no history and shows the reason in the window.
 */
class ControllerLayerEdits(private val controller: AnimatorWindowController) {

    fun layers(): List<LayerDef> = controller.fullAsset?.layers ?: emptyList()

    /**
     * Adds "New Layer" (or a free variant) at the top of the stack, with one motionless state, [OFF_STATE]: the layer
     * stays off until it gets states with clips and transitions into them. Returns its name.
     */
    fun add(base: String = "New Layer"): String? {
        val taken = layers().map { it.name }.toSet()
        var name = base
        var n = 2
        while (name in taken) name = "$base $n".also { n++ }
        val layer = LayerDef(name = name, defaultState = OFF_STATE, states = listOf(StateDef(OFF_STATE, "")))
        return if (controller.editFull(ControllerAction.ADD_LAYER) { it.copy(layers = it.layers + layer) }) name else null
    }

    /** Removes the layer and its box positions; its graph, if shown, gives way to the base states. */
    fun remove(name: String): Boolean {
        val ok = controller.editFull(ControllerAction.REMOVE_LAYER) { a ->
            if (a.layers.none { it.name == name }) a
            else a.copy(layers = a.layers.filterNot { it.name == name }, layout = LayerGraphs.renamedLayout(a.layout, name, null))
        }
        if (ok) controller.layerRenamed(name, null)
        return ok
    }

    /** Renames the layer; its box positions and, if shown, its graph follow. */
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

    /** The layer's weight while one of its clips plays, clamped to 0..1. */
    fun setWeight(name: String, weight: Float): Boolean =
        update(name) { it.copy(weight = if (weight.isNaN()) it.weight else weight.coerceIn(0f, 1f)) }

    /** Moves the layer [by] places in the stack (later layers play over earlier ones); false at either end. */
    fun move(name: String, by: Int): Boolean = controller.editFull(ControllerAction.MOVE_LAYER) { a ->
        val from = a.layers.indexOfFirst { it.name == name }
        val to = from + by
        if (from < 0 || to !in a.layers.indices) a
        else a.copy(layers = a.layers.toMutableList().apply { add(to, removeAt(from)) })
    }

    private fun update(name: String, change: (LayerDef) -> LayerDef): Boolean =
        controller.editFull(ControllerAction.SET_LAYER) { a -> a.withLayer(name, change) }

    private fun AnimationControllerAsset.withLayer(name: String, change: (LayerDef) -> LayerDef): AnimationControllerAsset {
        require(layers.any { it.name == name }) { "Unknown layer '$name'" }
        return copy(layers = layers.map { if (it.name == name) change(it) else it })
    }

    companion object {
        /** Name of the motionless state a new layer starts in (the layer is off while it plays). */
        const val OFF_STATE = "Off"
    }
}
