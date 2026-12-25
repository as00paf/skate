package com.pafoid.skate.engine.ecs.prefab

import kotlinx.serialization.json.JsonObject

/**
 * Override keys address same-named siblings by their ordinal, which changes when the prefab adds, removes or reorders
 * one. This moves keys made against one template to the same objects of another.
 */
internal class PrefabKeyMove(from: JsonObject, to: JsonObject) {
    private val guids = HashMap<String, String>().also { paths(from) { path, guid -> it[path] = guid } }
    private val pathsNow = HashMap<String, String>().also { paths(to) { path, guid -> it[guid] = path } }
    private val sameObjects = guids.values.any { it in pathsNow }

    /** Null when the object is no longer there; an added child's key then goes to the nearest ancestor left. */
    fun moved(key: String): String? {
        if (!sameObjects) return key
        val (path, component, property) = PrefabOverrideKey.parse(key)
        val target = when {
            path !in guids -> path
            component == PrefabOverrideKey.CHILD ->
                generateSequence(path) { it.substringBeforeLast('/', "") }.firstNotNullOf(::pathNow)
            else -> pathNow(path)
        }
        return target?.let { PrefabOverrideKey.of(it, component, property) }
    }

    private fun pathNow(path: String): String? = if (path.isEmpty()) path else guids[path]?.let(pathsNow::get)

    private fun paths(node: JsonObject, path: String = "", found: (String, String) -> Unit) {
        keyed(node.savedChildren) { it.savedName }.forEach { (key, child) ->
            val childPath = childPath(path, key)
            found(childPath, child.savedGuid)
            paths(child, childPath, found)
        }
    }
}
