package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.NodePos

object LayerGraphs {
    fun prefix(layer: String) = "@$layer/"

    fun view(full: AnimationControllerAsset, layer: String?): AnimationControllerAsset {
        val l = full.layers.firstOrNull { it.name == layer } ?: return full
        val p = prefix(l.name)
        return full.copy(
            defaultState = l.defaultState, states = l.states, transitions = l.transitions,
            layout = full.layout.filterKeys { it.startsWith(p) }.mapKeys { it.key.removePrefix(p) },
            tilts = emptyList(), layers = emptyList(), turnAround = null,
        )
    }

    fun merge(full: AnimationControllerAsset, layer: String?, edited: AnimationControllerAsset): AnimationControllerAsset {
        if (layer == null || full.layers.none { it.name == layer }) return edited
        val p = prefix(layer)
        return full.copy(
            name = edited.name, parameters = edited.parameters, motions = edited.motions, clips = edited.clips, poses = edited.poses, clipFits = edited.clipFits,
            layers = full.layers.map {
                if (it.name == layer) it.copy(defaultState = edited.defaultState, states = edited.states, transitions = edited.transitions) else it
            },
            layout = withLayerLayout(full.layout, layer, edited.layout),
        )
    }

    fun placed(full: AnimationControllerAsset): AnimationControllerAsset {
        val boxes = full.layers.fold(ControllerGraphView.positions(full)) { all, layer ->
            all + ControllerGraphView.positions(view(full, layer.name)).mapKeys { prefix(layer.name) + it.key }
        }
        return full.copy(layout = full.layout + boxes)
    }

    fun moved(full: AnimationControllerAsset, layer: String?, boxes: Map<String, NodePos>): AnimationControllerAsset {
        val p = layer?.let(::prefix).orEmpty()
        return placed(full).let { it.copy(layout = it.layout + boxes.mapKeys { box -> p + box.key }) }
    }

    fun withLayerLayout(layout: Map<String, NodePos>, layer: String, boxes: Map<String, NodePos>): Map<String, NodePos> {
        val p = prefix(layer)
        return layout.filterKeys { !it.startsWith(p) } + boxes.mapKeys { p + it.key }
    }

    fun renamedLayout(layout: Map<String, NodePos>, old: String, new: String?): Map<String, NodePos> {
        val p = prefix(old)
        val boxes = layout.filterKeys { it.startsWith(p) }.mapKeys { it.key.removePrefix(p) }
        val rest = layout.filterKeys { !it.startsWith(p) }
        return if (new == null) rest else withLayerLayout(rest, new, boxes)
    }
}
