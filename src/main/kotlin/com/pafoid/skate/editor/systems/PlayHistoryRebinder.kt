package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.GameObjectRef
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.jvm.internal.Ref

/**
 * Every object and component of the scenes open when Play starts, by scene slot and guid, so that the edit history set
 * aside at Play can follow them to the copies Stop restores.
 */
class PrePlayObjects(scenes: List<Scene>) {
    private data class Key(val slot: Int, val guid: String)
    private data class ComponentKey(val owner: Key, val type: Class<out Component>, val ordinal: Int)

    private val objects = IdentityHashMap<GameObject, Key>()
    private val components = IdentityHashMap<Component, ComponentKey>()

    init {
        scenes.forEachIndexed { slot, scene -> collect(slot, scene) }
    }

    private fun collect(slot: Int, go: GameObject) {
        val key = Key(slot, go.guid)
        objects[go] = key
        go.components.groupBy { it.javaClass }.forEach { (type, list) ->
            list.forEachIndexed { n, c -> components[c] = ComponentKey(key, type, n) }
        }
        go.children.forEach { collect(slot, it) }
    }

    /**
     * Finds, in [restored] (the scene now in each slot; null when its tab was closed), the copy of a pre-Play object or
     * component. Returns [NOT_TRACKED] for anything else, and [LOST] for a pre-Play object with no copy.
     */
    fun mapping(restored: List<Scene?>): (Any) -> Any {
        val byGuid = HashMap<Int, Map<String, GameObject>>()
        fun find(key: Key): GameObject? {
            val index = byGuid.getOrPut(key.slot) {
                val map = HashMap<String, GameObject>()
                fun index(go: GameObject) {
                    map.putIfAbsent(go.guid, go)
                    go.children.forEach(::index)
                }
                restored.getOrNull(key.slot)?.let(::index)
                map
            }
            return index[key.guid]
        }
        return { value ->
            when (value) {
                is GameObject -> objects[value]?.let { find(it) ?: LOST } ?: NOT_TRACKED
                is Component -> components[value]?.let { key ->
                    find(key.owner)?.components?.filter { it.javaClass == key.type }?.getOrNull(key.ordinal) ?: LOST
                } ?: NOT_TRACKED
                else -> NOT_TRACKED
            }
        }
    }

    companion object {
        val NOT_TRACKED = Any()
        val LOST = Any()
    }
}

/**
 * Points the commands of a history at the objects that replaced them, through [lookup] (see [PrePlayObjects.mapping]).
 *
 * Commands hold their targets in many ways (plain fields, [GameObjectRef], [ComponentRef], lists, maps, lambdas), so
 * the fields are rewritten by reflection. It walks only into commands, the command and play-change packages, ECS refs
 * and lambdas; services a command holds (managers, windows) are left alone. A command whose target cannot be rewritten
 * (a pre-Play object with no copy, or a JVM hidden-class lambda that captured one) is dropped, with every step that
 * depends on it: the older undo steps and the later redo steps.
 */
class PlayHistoryRebinder(private val lookup: (Any) -> Any) {
    private class Lost : RuntimeException(null, null, false, false)

    private val visited: MutableSet<Any> = Collections.newSetFromMap(IdentityHashMap())

    /** The steps of [history] that could follow their objects, and how many were dropped. */
    fun rebind(history: UndoRedoManager.History): Pair<UndoRedoManager.History, Int> {
        // Newest undo step first: once one is lost, the older ones are dropped with it.
        val undo = keepUntilLost(history.undo.asReversed()).asReversed()
        // The next redo is last.
        val redo = keepUntilLost(history.redo.asReversed()).asReversed()
        val dropped = history.undo.size - undo.size + history.redo.size - redo.size
        return UndoRedoManager.History(undo, redo) to dropped
    }

    private fun keepUntilLost(commands: List<Command>): List<Command> {
        val kept = ArrayList<Command>()
        for (command in commands) {
            if (!rebind(command)) break
            kept += command
        }
        return kept
    }

    /** False when [command] holds a pre-Play object it cannot be pointed away from. */
    fun rebind(command: Command): Boolean = try {
        walk(command)
        true
    } catch (_: Lost) {
        visited.clear()
        false
    }

    private fun walk(obj: Any) {
        if (visited.add(obj)) walkFields(obj)
    }

    private fun walkFields(obj: Any) {
        var type: Class<*>? = obj.javaClass
        while (type != null && type != Any::class.java) {
            type.declaredFields.forEach { rewriteField(obj, it) }
            type = type.superclass
        }
    }

    private fun rewriteField(obj: Any, field: Field) {
        if (Modifier.isStatic(field.modifiers) || field.type.isPrimitive || !field.trySetAccessible()) return
        val value = field.get(obj)
        val next = rewriteNullable(value)
        if (next !== value) setField(obj, field, next)
    }

    private fun setField(obj: Any, field: Field, next: Any?) {
        try {
            field.set(obj, next)
        } catch (_: IllegalAccessException) {
            throw Lost() // a final field of a hidden class (an invokedynamic lambda)
        } catch (_: IllegalArgumentException) {
            throw Lost()
        }
    }

    private fun rewrite(value: Any): Any {
        val found = lookup(value)
        if (found === PrePlayObjects.LOST) throw Lost()
        if (found !== PrePlayObjects.NOT_TRACKED) return found
        return when {
            value is GameObject || value is Component -> value
            value is Pair<*, *> -> rewritePair(value, ::rewriteNullable)
            // A collection or object shared by several steps is rewritten once.
            !visited.add(value) -> value
            holdsCommandTargets(value) -> value.also(::walkFields)
            else -> rewriteContainer(value, ::rewriteNullable)
        }
    }

    private fun rewriteNullable(value: Any?): Any? = value?.let(::rewrite)
}

/** Packages whose objects a command may hold its targets in. */
private val WALKED_PACKAGES = listOf(
    "com.pafoid.skate.editor.commands.",
    "com.pafoid.skate.editor.systems.playchanges.",
)

internal fun holdsCommandTargets(value: Any): Boolean {
    val type = value.javaClass
    val name = type.name
    return value is Command || value is GameObjectRef || value is ComponentRef<*> ||
        value is Ref.ObjectRef<*> ||
        WALKED_PACKAGES.any { name.startsWith(it) } ||
        type.isHidden || type.isSynthetic || (value is Function<*> && name.contains("\$lambda"))
}

/** An array, list, set or map with each item passed through [item]; anything else as it is. */
private fun rewriteContainer(value: Any, item: (Any?) -> Any?): Any = when (value) {
    is Array<*> -> value.also { rewriteArray(it, item) }
    is List<*> -> rewriteList(value, item)
    is Set<*> -> rewriteSet(value, item)
    is Map<*, *> -> rewriteMap(value, item)
    else -> value
}

private fun rewriteArray(array: Array<*>, item: (Any?) -> Any?) {
    @Suppress("UNCHECKED_CAST")
    val items = array as Array<Any?>
    for (i in items.indices) items[i] = item(items[i])
}

/** [original] itself, changed in place when it can be, or a copy made by [copy] when it is read-only. */
private fun <T : Any> inPlaceOrCopy(original: T, unchanged: Boolean, update: (T) -> Unit, copy: () -> T): T = when {
    unchanged -> original
    else -> try {
        update(original)
        original
    } catch (_: UnsupportedOperationException) {
        copy()
    }
}

@Suppress("UNCHECKED_CAST")
private fun rewriteList(list: List<*>, item: (Any?) -> Any?): Any {
    val out = list.map(item)
    return inPlaceOrCopy(
        list,
        out.indices.all { out[it] === list[it] },
        { (it as MutableList<Any?>).let { m -> out.forEachIndexed { i, v -> if (v !== m[i]) m[i] = v } } },
    ) { ArrayList(out) }
}

@Suppress("UNCHECKED_CAST")
private fun rewriteSet(set: Set<*>, item: (Any?) -> Any?): Any {
    val out = set.map(item)
    return inPlaceOrCopy(
        set,
        out.zip(set).all { (a, b) -> a === b },
        {
            (it as MutableSet<Any?>).clear()
            it.addAll(out)
        },
    ) { LinkedHashSet(out) }
}

@Suppress("UNCHECKED_CAST")
private fun rewriteMap(map: Map<*, *>, item: (Any?) -> Any?): Any {
    val out = map.entries.map { (k, v) -> item(k) to item(v) }
    return inPlaceOrCopy(
        map,
        out.zip(map.entries).all { (n, o) -> n.first === o.key && n.second === o.value },
        {
            (it as MutableMap<Any?, Any?>).clear()
            out.forEach { (k, v) -> it[k] = v }
        },
    ) { out.toMap(LinkedHashMap()) }
}

private fun rewritePair(pair: Pair<*, *>, item: (Any?) -> Any?): Any {
    val first = item(pair.first)
    val second = item(pair.second)
    return if (first === pair.first && second === pair.second) pair else Pair(first, second)
}
