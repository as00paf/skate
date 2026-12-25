package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UIElementComponent

internal fun GameObject.demoObjects(): List<GameObject> {
    val groups = FeatureShowcase.AREAS.map(FeatureShowcase::areaName).toSet()
    return children.flatMap { if (it.name in groups) it.children else listOf(it) }
}

internal fun showOnlyLegendZone(canvas: GameObject, zone: ShowcaseLayout.Zone) {
    val panel = canvas.getAllChildren().single { it.name == ShowcaseLegend.PANEL }
    ShowcaseLayout.ZONES.forEach { other ->
        val section = panel.children.single { it.name == ShowcaseLegend.sectionName(other) }
        val areas = section.children.single { it.name == ShowcaseLegend.areasName(other) }
        val box = section.requireComponent<UIElementComponent>()
        val list = areas.requireComponent<UIElementComponent>()
        box.visible = other === zone
        list.visible = other === zone
        box.height = if (other === zone) list.y + list.height else ShowcaseLegend.ROW
    }
}

internal fun GameObject.descendants(): List<GameObject> = children.flatMap { listOf(it) + it.descendants() }
