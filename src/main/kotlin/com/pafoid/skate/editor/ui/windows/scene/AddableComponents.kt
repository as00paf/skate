package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.GameComponents
import com.pafoid.skate.engine.ecs.components.SceneComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import com.pafoid.skate.engine.gameplay.skate.player.SkateComboComponent
import java.text.Normalizer
import kotlin.reflect.KClass

class AddableComponent(
    val type: KClass<out Component>,
    val category: ComponentCategory = ComponentCategory.GAME,
    val create: () -> Component,
) {
    val nameKey: String get() = nameKey(type)

    companion object {
        fun nameKey(type: KClass<out Component>) = "component.${type.java.simpleName}"
    }
}

/**
 * What the Add Component menu offers: the engine's [ComponentType]s that can be created, then the components registered
 * in [GameComponents]: the built-in skate components in Gameplay, beside swim, and a game's own in Game.
 */
object AddableComponents {
    /** The engine's creatable component types; their classes need one instance each, so they are made once. */
    private val engine: List<AddableComponent> by lazy {
        ComponentType.entries.filter { it.addable }.mapNotNull { type ->
            type.instantiate()?.let { sample -> AddableComponent(sample::class, ComponentCategory.of(type)) { type.instantiate()!! } }
        }
    }

    /** Built-in skate components: registered in [GameComponents] while they live outside the `engine` package. */
    private val BUILT_IN: Map<KClass<out Component>, ComponentCategory> = mapOf(
        SkateStateComponent::class to ComponentCategory.GAMEPLAY,
        SkateComboComponent::class to ComponentCategory.GAMEPLAY,
        SkateTrickInputComponent::class to ComponentCategory.GAMEPLAY,
    )

    fun all(): List<AddableComponent> = engine + GameComponents.all.map {
        AddableComponent(it.type, BUILT_IN[it.type] ?: ComponentCategory.GAME, it.create)
    }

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

    fun grouped(target: GameObject, filter: String, name: (String) -> String): List<Pair<String, List<Pair<AddableComponent, String>>>> =
        menu(target, filter, name).groupBy { it.first.category }.map { (category, rows) -> name(category.nameKey) to rows }

    private fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(DIACRITICS, "").lowercase()

    private val DIACRITICS = Regex("\\p{Mn}+")
}
