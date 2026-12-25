package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentCategory
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.SceneComponent
import java.text.Normalizer
import kotlin.reflect.KClass

class AddableComponent(
    val type: KClass<out Component>,
    val category: ComponentCategory,
    val create: () -> Component,
) {
    val nameKey: String get() = ComponentRegistry.nameKey(type)
}

object AddableComponents {
    fun all(): List<AddableComponent> = ComponentRegistry.all.mapNotNull { entry ->
        entry.create?.takeIf { entry.addable }?.let { AddableComponent(entry.type, entry.category, it) }
    }

    fun fits(type: KClass<out Component>, target: GameObject): Boolean =
        SceneComponent::class.java.isAssignableFrom(type.java) == (target is Scene)

    fun menu(target: GameObject, filter: String, name: (String) -> String): List<Pair<AddableComponent, String>> {
        val present = target.components.mapTo(HashSet()) { it::class }
        val f = fold(filter.trim())
        return all()
            .filter { it.type !in present && fits(it.type, target) }
            .map { it to name(it.nameKey) }
            .filter { (entry, label) ->
                f.isEmpty() || f in fold(label) || f in fold(entry.type.java.simpleName) || f in fold(name(entry.category.nameKey))
            }
            .sortedWith(compareBy({ it.first.category.ordinal }, { fold(it.second) }))
    }

    fun grouped(target: GameObject, filter: String, name: (String) -> String): List<Pair<String, List<Pair<AddableComponent, String>>>> =
        menu(target, filter, name).groupBy { it.first.category }.map { (category, rows) -> name(category.nameKey) to rows }

    internal fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(DIACRITICS, "").lowercase()

    private val DIACRITICS = Regex("\\p{Mn}+")
}
