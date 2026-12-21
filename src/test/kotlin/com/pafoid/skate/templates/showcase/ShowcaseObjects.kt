package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.ecs.GameObject

/**
 * The showcase's objects as one flat list, as before SMP-31 grouped them: the root's objects, each `[Area] Area`
 * group replaced by its children (its pad first).
 */
internal fun GameObject.demoObjects(): List<GameObject> {
    val groups = FeatureShowcase.AREAS.map(FeatureShowcase::areaName).toSet()
    return children.flatMap { if (it.name in groups) it.children else listOf(it) }
}

internal fun GameObject.descendants(): List<GameObject> = children.flatMap { listOf(it) + it.descendants() }
