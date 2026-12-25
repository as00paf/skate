package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.commands.objects.TransformCommand
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import java.lang.reflect.Field
import java.util.IdentityHashMap

object MultiEdit {
    private val mirrors = IdentityHashMap<Component, List<Component>>()

    fun shared(objects: List<GameObject>): List<Component> {
        val primary = objects.lastOrNull() ?: return emptyList()
        val others = objects.dropLast(1)
        return primary.components.filter { c -> others.all { o -> o.components.any { it.javaClass == c.javaClass } } }
            .distinctBy { it.javaClass }
            .sortedBy { it.javaClass.simpleName }
    }

    fun inspect(objects: List<GameObject>) {
        mirrors.clear()
        if (objects.size < 2) return
        val others = objects.dropLast(1)
        shared(objects).forEach { c -> mirrors[c] = others.mapNotNull { o -> o.components.firstOrNull { it.javaClass == c.javaClass } } }
    }

    fun clear() = mirrors.clear()

    fun mirrorsOf(component: Component): List<Component> = mirrors[component].orEmpty()

    fun mirrorFields(component: Component, changes: Map<Field, Change>): List<Pair<Component, Map<Field, Change>>> =
        mirrorsOf(component).map { other ->
            other to changes.mapValues { (field, change) -> Change(ComponentValues.capture(other, field), change.after) }
        }.filter { (_, c) -> c.values.any { it.before != it.after } }

    fun mirrorTransform(entry: TransformCommand.Entry): List<TransformCommand.Entry> {
        val primary = entry.gameObject.components.firstOrNull { it is Transform } ?: return emptyList()
        return mirrorsOf(primary).filterIsInstance<Transform>().mapNotNull { other ->
            val go = other.gameObject ?: return@mapNotNull null
            val updated = TransformCommand.snapshot(other)
            TransformCommand.copyChangedAxes(entry.old, entry.edited, updated)
            if (updated == other) null else TransformCommand.Entry(go, other, updated)
        }
    }
}
