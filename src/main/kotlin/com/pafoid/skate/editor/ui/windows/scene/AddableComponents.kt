package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.GameComponents
import com.pafoid.skate.engine.ecs.components.SceneComponent
import java.text.Normalizer
import kotlin.reflect.KClass

/** One Add Component menu entry (EDT-124): a component class, how to make a new one, and its group (EDT-109). */
class AddableComponent(
    val type: KClass<out Component>,
    val category: ComponentCategory = ComponentCategory.GAME,
    val create: () -> Component,
) {
    /** The translated name's key, `component.<Class>` (next to its `component.<Class>.<field>` labels). */
    val nameKey: String get() = nameKey(type)

    companion object {
        fun nameKey(type: KClass<out Component>) = "component.${type.java.simpleName}"
    }
}

/**
 * What the Add Component menu offers (EDT-124): the engine's [ComponentType]s that can be created, then the
 * components a game registered in [GameComponents] (the skater's state, combo and trick input). Pure, so the menu's
 * list is tested without ImGui.
 */
object AddableComponents {
    /** The engine's creatable component types; their classes need one instance each, so they are made once. */
    private val engine: List<AddableComponent> by lazy {
        ComponentType.entries.filter { it.addable }.mapNotNull { type ->
            type.instantiate()?.let { sample -> AddableComponent(sample::class, ComponentCategory.of(type)) { type.instantiate()!! } }
        }
    }

    fun all(): List<AddableComponent> = engine + GameComponents.all.map { AddableComponent(it.type, ComponentCategory.GAME, it.create) }

    /** Whether [type] belongs on [target]: scene components on the scene, the others on objects. */
    fun fits(type: KClass<out Component>, target: GameObject): Boolean =
        SceneComponent::class.java.isAssignableFrom(type.java) == (target is Scene)

    /**
     * The menu rows for [target] with their names ([name] translates a key): components it can take and does not
     * have yet whose translated name, class or translated group contains [filter] (case and accents ignored, so
     * "etat" finds "État du skate"), by group in [ComponentCategory] order, then by name.
     */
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

    /** [menu]'s rows under their group's translated name, in menu order. */
    fun grouped(target: GameObject, filter: String, name: (String) -> String): List<Pair<String, List<Pair<AddableComponent, String>>>> =
        menu(target, filter, name).groupBy { it.first.category }.map { (category, rows) -> name(category.nameKey) to rows }

    /** Lower case without accents, for search. */
    private fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(DIACRITICS, "").lowercase()

    private val DIACRITICS = Regex("\\p{Mn}+")
}
