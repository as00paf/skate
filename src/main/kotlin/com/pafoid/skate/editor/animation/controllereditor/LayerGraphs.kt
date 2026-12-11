package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.NodePos

/**
 * EDT-169: a controller layer's states and transitions shown and edited as a controller of their own, so the Animator
 * window's graph, inspectors and edits work on a layer the way they work on the base states.
 *
 * [view] gives the layer as a controller: its default state, states and transitions, with the controller's shared
 * parts (parameters, motions, clips, poses). [merge] writes an edited view back into its layer. A layer's box
 * positions live in the controller's editor-only `layout`, under keys prefixed by [prefix].
 */
object LayerGraphs {
    /** Layout key prefix of [layer]'s boxes. */
    fun prefix(layer: String) = "@$layer/"

    /** [full] as the graph of [layer]; [full] itself for the base graph (null) or a layer it does not have. */
    fun view(full: AnimationControllerAsset, layer: String?): AnimationControllerAsset {
        val l = full.layers.firstOrNull { it.name == layer } ?: return full
        val p = prefix(l.name)
        return full.copy(
            defaultState = l.defaultState, states = l.states, transitions = l.transitions,
            layout = full.layout.filterKeys { it.startsWith(p) }.mapKeys { it.key.removePrefix(p) },
            tilts = emptyList(), layers = emptyList(),
        )
    }

    /**
     * Writes [edited], a [view] of [layer] after an edit, back into [full]: the layer's states, transitions, default
     * state and box positions, and the shared parts the edit may have changed (parameters it declared, motions,
     * clips, poses, name). Graph edits only add parameters; renames and removals are made on the whole controller, so
     * they reach every layer.
     */
    fun merge(full: AnimationControllerAsset, layer: String?, edited: AnimationControllerAsset): AnimationControllerAsset {
        if (full.layers.none { it.name == layer }) return edited
        val p = prefix(layer!!)
        return full.copy(
            name = edited.name, parameters = edited.parameters, motions = edited.motions, clips = edited.clips, poses = edited.poses, clipFits = edited.clipFits,
            layers = full.layers.map {
                if (it.name == layer) it.copy(defaultState = edited.defaultState, states = edited.states, transitions = edited.transitions) else it
            },
            layout = withLayerLayout(full.layout, layer, edited.layout),
        )
    }

    /** [layout] with [layer]'s boxes replaced by [boxes] (keyed by state name). */
    fun withLayerLayout(layout: Map<String, NodePos>, layer: String, boxes: Map<String, NodePos>): Map<String, NodePos> {
        val p = prefix(layer)
        return layout.filterKeys { !it.startsWith(p) } + boxes.mapKeys { p + it.key }
    }

    /** [layout] with [old]'s boxes moved to [new] (layer rename), or dropped when [new] is null (layer removed). */
    fun renamedLayout(layout: Map<String, NodePos>, old: String, new: String?): Map<String, NodePos> {
        val p = prefix(old)
        val boxes = layout.filterKeys { it.startsWith(p) }.mapKeys { it.key.removePrefix(p) }
        val rest = layout.filterKeys { !it.startsWith(p) }
        return if (new == null) rest else withLayerLayout(rest, new, boxes)
    }
}
