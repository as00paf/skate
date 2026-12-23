package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeepsSceneData
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.RenderComponent
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap

internal class CommandScenes(private val openScenes: () -> List<Scene>) {
    fun editedBy(command: Command): Set<Scene> {
        if (command is KeepsSceneData) return emptySet()
        val targets = CommandTargets().also { it.visit(command) }
        return targets.scenes.ifEmpty { openScenes().filterTo(identitySet()) { it.owns(targets.materials) } }
    }

    private fun GameObject.owns(materials: Set<Material>): Boolean {
        if (materials.isEmpty()) return false
        val own = components.any { it is RenderComponent && it.materialPath == null && it.material in materials }
        return own || children.any { it.owns(materials) }
    }
}

private class CommandTargets {
    val scenes = identitySet<Scene>()
    val materials = identitySet<Material>()
    private val visited = identitySet<Any>()

    fun visit(value: Any?) {
        when (value) {
            null -> return
            is GameObject -> sceneOf(value)?.let(scenes::add)
            is Component -> value.gameObject?.let(::visit)
            is Material -> materials += value
            else -> if (visited.add(value)) visitContents(value)
        }
    }

    private fun visitContents(value: Any) {
        when {
            holdsCommandTargets(value) -> fieldsOf(value).forEach(::visit)
            value is Pair<*, *> -> value.toList().forEach(::visit)
            value is Array<*> -> value.forEach(::visit)
            value is List<*> || value is Set<*> -> (value as Collection<*>).forEach(::visit)
            value is Map<*, *> -> value.forEach { (key, item) ->
                visit(key)
                visit(item)
            }
        }
    }

    private fun fieldsOf(value: Any): List<Any?> =
        generateSequence<Class<*>>(value.javaClass) { it.superclass }
            .flatMap { it.declaredFields.asSequence() }
            .filter { !Modifier.isStatic(it.modifiers) && !it.type.isPrimitive && it.trySetAccessible() }
            .map { it.get(value) }
            .toList()
}

internal fun sceneOf(gameObject: GameObject): Scene? =
    generateSequence(gameObject) { it.parent }.filterIsInstance<Scene>().firstOrNull()

private fun <T> identitySet(): MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())
