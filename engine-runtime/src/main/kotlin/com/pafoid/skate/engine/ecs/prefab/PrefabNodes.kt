package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.assets.serialization.array
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val TYPE_KEY = "type"
private const val INDEX = "index"
private const val ADDED_OBJECT = "object"
private val WHOLE = setOf(PrefabOverrideKey.ADDED, PrefabOverrideKey.REMOVED)

internal val JsonObject.savedComponents: List<JsonObject> get() = array("components").orEmpty().map { it.jsonObject }
internal val JsonObject.savedChildren: List<JsonObject> get() = array("children").orEmpty().map { it.jsonObject }
internal val JsonObject.savedName: String get() = this["name"]?.jsonPrimitive?.content ?: ""
internal val JsonObject.savedGuid: String get() = this["guid"]?.jsonPrimitive?.content ?: ""
internal val JsonObject.componentType: String
    get() = this[TYPE_KEY]?.jsonPrimitive?.content?.substringAfterLast('.') ?: "Component"

internal fun JsonObject.with(components: List<JsonObject>, children: List<JsonObject>) =
    JsonObject(this + mapOf("components" to JsonArray(components), "children" to JsonArray(children)))

internal fun <T> keyed(items: List<T>, keyOf: (T) -> String): List<Pair<String, T>> {
    val counts = HashMap<String, Int>()
    return items.map {
        val key = keyOf(it)
        val n = counts.getOrDefault(key, 0)
        counts[key] = n + 1
        "$key#$n" to it
    }
}

internal fun childPath(parent: String, child: String) = if (parent.isEmpty()) child else "$parent/$child"

/** The value of an added child's override: where it is among its siblings, and all of it. */
internal class AddedChild(val index: Int, val node: JsonObject) {
    fun toJson() = JsonObject(mapOf(INDEX to JsonPrimitive(index), ADDED_OBJECT to node))

    companion object {
        fun of(value: JsonElement): AddedChild {
            val fields = value.jsonObject
            val index = fields.getValue(INDEX).jsonPrimitive.content.toInt()
            return AddedChild(index, fields.getValue(ADDED_OBJECT).jsonObject)
        }
    }
}

/**
 * Pairs a template's children with an instance's. By guid ([instanceChildGuid]), so renaming, deleting or adding one
 * never shifts the others. By name and position when no guid of the instance comes from the template: a copy has new
 * guids everywhere, and a prefab can be made again from other objects.
 */
internal class PrefabNodeMatch(private val rootGuid: String, template: JsonObject, instanceGuids: Set<String>) {
    private val byName = descendants(template).none { instanceChildGuid(rootGuid, it.savedGuid) in instanceGuids }

    /** For each of [template], its child of [instance] or null. */
    fun <T : Any> pair(
        template: List<JsonObject>,
        instance: List<T>,
        guid: (T) -> String,
        name: (T) -> String,
    ): List<T?> {
        if (byName) {
            val named = keyed(instance, name).toMap()
            return keyed(template) { it.savedName }.map { (key, _) -> named[key] }
        }
        val known = instance.associateBy(guid)
        return template.map { known[instanceChildGuid(rootGuid, it.savedGuid)] }
    }

    companion object {
        fun descendants(node: JsonObject): Sequence<JsonObject> =
            node.savedChildren.asSequence().flatMap { sequenceOf(it) + descendants(it) }
    }
}

/**
 * [template] with [overrides] on it. An added child whose parent the prefab no longer has goes under the nearest
 * ancestor left. [addedGuid] gives the guid an added child gets in [result].
 */
internal class PrefabMerge(
    template: JsonObject,
    overrides: Map<String, JsonElement>,
    private val addedGuid: (String) -> String = { it },
) {
    private class Override(val key: String, val component: String, val property: String, val value: JsonElement)

    private val unused = overrides.keys.toMutableSet()
    private val byPath: Map<String, List<Override>> = overrides.entries
        .map { (key, value) -> PrefabOverrideKey.parse(key).let { (path, c, p) -> path to Override(key, c, p, value) } }
        .groupBy({ it.first }, { it.second })
    private val removedGuids: Map<String, String> = byPath.values.flatten()
        .filter { it.component == PrefabOverrideKey.OBJECT && it.property == PrefabOverrideKey.REMOVED }
        .associate { it.value.jsonPrimitive.content to it.key }
    private val added: Map<String, List<AddedChild>>

    val result: JsonObject

    /** The keys the prefab no longer has a place for. */
    val dropped: List<String>

    init {
        val paths = HashSet<String>().also { collectPaths(template, "", it) }
        added = byPath.entries
            .flatMap { (path, list) -> list.filter { it.component == PrefabOverrideKey.CHILD }.map { path to it } }
            .groupBy({ (path, _) -> nearest(path, paths) }) { (path, override) ->
                unused.remove(override.key)
                AddedChild.of(override.value).let { if (path in paths) it else AddedChild(Int.MAX_VALUE, it.node) }
            }
        result = walk(template, "")
        dropped = unused.toList()
    }

    private fun collectPaths(node: JsonObject, path: String, out: MutableSet<String>) {
        out += path
        keptChildren(node).forEach { (key, child) -> collectPaths(child, childPath(path, key), out) }
    }

    private fun keptChildren(node: JsonObject): List<Pair<String, JsonObject>> =
        keyed(node.savedChildren) { it.savedName }.filter { (_, child) ->
            val removal = removedGuids[child.savedGuid]
            if (removal != null) unused.remove(removal)
            removal == null
        }

    private fun nearest(path: String, paths: Set<String>): String =
        generateSequence(path) { it.substringBeforeLast('/', "") }.first { it in paths }

    private fun walk(node: JsonObject, path: String): JsonObject {
        val here = byPath[path].orEmpty().groupBy { it.component }
        val children = keptChildren(node).map { (key, child) -> walk(child, childPath(path, key)) }.toMutableList()
        added[path].orEmpty().sortedBy { it.index }.forEach {
            val guid = JsonPrimitive(addedGuid(it.node.savedGuid))
            children.add(it.index.coerceAtMost(children.size), JsonObject(it.node + ("guid" to guid)))
        }
        val own = here[PrefabOverrideKey.OBJECT].orEmpty().filter { it.property != PrefabOverrideKey.REMOVED }
        return overridden(node, own).with(components(node, here), children)
    }

    private fun components(node: JsonObject, here: Map<String, List<Override>>): List<JsonObject> {
        val template = keyed(node.savedComponents) { it.componentType }
        val known = template.mapTo(HashSet()) { it.first }
        val kept = template.mapNotNull { (key, component) ->
            val overrides = here[key].orEmpty()
            val whole = overrides.firstOrNull { it.property in WHOLE }
            when (whole?.property) {
                null -> overridden(component, overrides)
                PrefabOverrideKey.ADDED -> use(whole)
                else -> null.also { unused.remove(whole.key) }
            }
        }
        val more = here.filterKeys { it !in known }.values.flatten().filter { it.property == PrefabOverrideKey.ADDED }
        return kept + more.map(::use)
    }

    private fun use(added: Override): JsonObject = added.value.jsonObject.also { unused.remove(added.key) }

    private fun overridden(node: JsonObject, overrides: List<Override>): JsonObject {
        overrides.forEach { unused.remove(it.key) }
        return JsonObject(node + overrides.associate { it.property to it.value })
    }
}
