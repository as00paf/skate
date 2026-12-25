package com.pafoid.skate.engine.ecs.prefab

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val INDEX = "index"
private const val AFTER = "after"
private const val BEFORE = "before"
private const val ADDED_OBJECT = "object"

/**
 * The value of an added child's override: all of it, and where it is among its siblings. [after] and [before] are the
 * template guids of the nearest children of the prefab around it, so it stays next to them when others come, go or
 * move; [index] counts when neither is left.
 */
internal class AddedChild(
    val index: Int,
    val node: JsonObject,
    val after: String? = null,
    val before: String? = null,
) {
    fun toJson(): JsonObject {
        val neighbours = listOf(AFTER to after, BEFORE to before)
            .mapNotNull { (key, guid) -> guid?.let { key to JsonPrimitive(it) } }
        return JsonObject(mapOf(INDEX to JsonPrimitive(index)) + neighbours + (ADDED_OBJECT to node))
    }

    companion object {
        fun of(value: JsonElement): AddedChild {
            val fields = value.jsonObject
            return AddedChild(
                fields.getValue(INDEX).jsonPrimitive.content.toInt(),
                fields.getValue(ADDED_OBJECT).jsonObject,
                fields[AFTER]?.jsonPrimitive?.content,
                fields[BEFORE]?.jsonPrimitive?.content,
            )
        }
    }
}

/** The children of one parent in an instance. [templateGuids] has null for each child the instance added. */
internal class PrefabChildOrder(private val children: List<JsonObject>, private val templateGuids: List<String?>) {
    /** Null when the prefab's own children are in the order of [template]. */
    fun changedFrom(template: List<String>): JsonArray? {
        val own = templateGuids.filterNotNull()
        val kept = own.toSet()
        return if (own == template.filter { it in kept }) null else JsonArray(own.map(::JsonPrimitive))
    }

    fun added(): List<AddedChild> {
        val after = nearest(templateGuids)
        val before = nearest(templateGuids.asReversed()).asReversed()
        return children.indices.filter { templateGuids[it] == null }
            .map { AddedChild(it, children[it], after[it], before[it + 1]) }
    }

    private fun nearest(guids: List<String?>) = guids.runningFold(null as String?) { last, guid -> guid ?: last }

    companion object {
        /** A child that is not in [order] goes right after the one it follows in the prefab. */
        fun ordered(template: List<JsonObject>, order: JsonElement?): List<JsonObject> {
            if (order == null) return template
            val known = template.mapTo(HashSet()) { it.savedGuid }
            val guids = order.jsonArray.map { it.jsonPrimitive.content }.filterTo(ArrayList()) { it in known }
            val placed = guids.toHashSet()
            var previous: String? = null
            template.forEach {
                if (placed.add(it.savedGuid)) guids.add(guids.indexOf(previous) + 1, it.savedGuid)
                previous = it.savedGuid
            }
            val position = guids.withIndex().associate { (i, guid) -> guid to i }
            return template.sortedBy { position[it.savedGuid] }
        }

        /** [own] with [added] among them; [asChild] gives the object to insert. */
        fun inserted(
            own: List<JsonObject>,
            added: List<AddedChild>,
            asChild: (AddedChild) -> JsonObject,
        ): List<JsonObject> {
            val guids = own.mapTo(HashSet()) { it.savedGuid }
            val sorted = added.sortedBy { it.index }
            val after = sorted.filter { it.after in guids }.groupByTo(HashMap()) { it.after }
            val before = sorted.filter { it.after !in guids && it.before in guids }.groupByTo(HashMap()) { it.before }
            val result = own.flatMapTo(ArrayList()) {
                val first = before.remove(it.savedGuid).orEmpty().map(asChild)
                first + it + after.remove(it.savedGuid).orEmpty().map(asChild)
            }
            sorted.filter { it.after !in guids && it.before !in guids }.forEach {
                result.add(it.index.coerceAtMost(result.size), asChild(it))
            }
            return result
        }
    }
}
