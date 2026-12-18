package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ui.ContainerScreenComponent
import com.pafoid.skate.engine.ui.InventoryScreenComponent
import com.pafoid.skate.engine.ui.PauseMenuComponent
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiKind
import kotlin.reflect.KClass

/** The stock pause menu, inventory and container screens a template puts in its scenes, as Create > UI makes them. */
object TemplateScreens {
    private val markers: Map<UiKind, KClass<*>> = mapOf(
        UiKind.PAUSE_MENU to PauseMenuComponent::class,
        UiKind.INVENTORY_SCREEN to InventoryScreenComponent::class,
        UiKind.CONTAINER_SCREEN to ContainerScreenComponent::class,
    )

    /** Adds each of [kinds] that [scene] does not hold yet, at its top level, named [prefix] + its stock name. */
    fun addTo(scene: Scene, kinds: Set<UiKind>, prefix: String = "") {
        kinds.filter { it in markers && !holds(scene, it) }.forEach { kind ->
            scene.addChild(UiFactory.create(kind).addComponent(Transform()).also { it.name = prefix + it.name })
        }
    }

    fun holds(node: GameObject, kind: UiKind): Boolean {
        val marker = markers[kind] ?: return false
        return node.children.any { child -> child.components.any { marker.isInstance(it) } || holds(child, kind) }
    }
}
