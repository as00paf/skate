package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIElementComponent

/**
 * The showcase's objects as one flat list, as before SMP-31 grouped them: the root's objects, each `[Area] Area`
 * group replaced by its children (its pad first).
 */
internal fun GameObject.demoObjects(): List<GameObject> {
    val groups = FeatureShowcase.AREAS.map(FeatureShowcase::areaName).toSet()
    return children.flatMap { if (it.name in groups) it.children else listOf(it) }
}

internal fun showOnlyLegendZone(canvas: GameObject, zone: ShowcaseLayout.Zone) {
    val panel = canvas.getAllChildren().single { it.name == ShowcaseLegend.PANEL }
    ShowcaseLayout.ZONES.forEach { other ->
        val section = panel.children.single { it.name == ShowcaseLegend.sectionName(other) }
        val areas = section.children.single { it.name == ShowcaseLegend.areasName(other) }
        listOf(section, areas).forEach { it.getComponent<UIElementComponent>()?.visible = other === zone }
    }
}

internal fun GameObject.descendants(): List<GameObject> = children.flatMap { listOf(it) + it.descendants() }
