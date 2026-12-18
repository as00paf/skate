package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind

/** The stock pause menu, inventory and container screens a template puts in its scenes, as Create > UI makes them. */
object TemplateScreens {
    /** Adds each of [kinds] that [scene] does not hold yet, at its top level, named [prefix] + its stock name. */
    fun addTo(scene: Scene, kinds: Set<UiKind>, prefix: String = "") {
        kinds.filter { it in UiFactory.MARKED_SCREENS && !holds(scene, it) }.forEach { kind ->
            scene.addChild(UiFactory.create(kind).addComponent(Transform()).also { it.name = prefix + it.name })
        }
    }

    fun holds(node: GameObject, kind: UiKind): Boolean =
        node.children.any { UiFactory.kindOf(it) == kind || holds(it, kind) }
}
