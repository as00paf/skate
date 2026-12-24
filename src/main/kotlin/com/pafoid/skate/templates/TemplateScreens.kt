package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind

object TemplateScreens {
    fun addTo(scene: Scene, kinds: Set<UiKind>, prefix: String = "") {
        kinds.filter { it in UiFactory.MARKED_SCREENS && !holds(scene, it) }.forEach { kind ->
            scene.addChild(UiFactory.create(kind).addComponent(Transform()).also { it.name = prefix + it.name })
        }
    }

    fun holds(node: GameObject, kind: UiKind): Boolean =
        node.children.any { UiFactory.kindOf(it) == kind || holds(it, kind) }
}
