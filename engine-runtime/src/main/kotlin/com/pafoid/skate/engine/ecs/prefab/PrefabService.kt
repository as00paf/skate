package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.security.MessageDigest
import java.util.Collections
import java.util.UUID
import java.util.WeakHashMap

/**
 * [template] is what the `.prefab` file holds: its references are GUIDs and `engine:` names, never paths of this
 * machine. [PrefabService] looks them up each time it builds objects from it.
 */
class PrefabAsset(val id: String, val template: JsonObject) {
    /**
     * An instance stamped with another hash was captured against an older prefab. It is the same wherever the project
     * folder is, and whether or not the files the prefab references exist.
     */
    val hash: String by lazy {
        MessageDigest.getInstance("SHA-256").digest(template.toString().toByteArray())
            .take(HASH_BYTES).joinToString("") { "%02x".format(it) }
    }

    @Volatile
    internal var savedNow: Pair<Int, JsonObject>? = null
}

class PrefabRefreshResult(val changed: Boolean, val droppedOverrides: List<String>)

/**
 * Override addressing: `nodePath|component|property`.
 * - nodePath: `""` for the root, otherwise `name#ordinal` segments joined by `/` (ordinal among same-named siblings).
 * - component: `TypeName#ordinal` (ordinal among components of that type), or [OBJECT] for the GameObject's own fields.
 * - property: top-level serialized property name.
 *
 * What an instance added, removed or reordered is an override too:
 * - an added child: `parentPath|@child|guid`, the value is the whole object and its place among its siblings;
 * - the order of the prefab's own children: `parentPath|@object|@order`, the value is their guids in the template;
 * - a removed child: `nodePath|@object|@removed`, the value is its guid in the template;
 * - an added component: `nodePath|component|@added`, the value is the component; a removed one: `@removed`.
 */
object PrefabOverrideKey {
    const val OBJECT = "@object"
    const val CHILD = "@child"
    const val ADDED = "@added"
    const val REMOVED = "@removed"
    const val ORDER = "@order"
    private const val CHILDREN_LABEL = "children"

    enum class Change { VALUE, ADDED, REMOVED, REORDERED }

    fun changeOf(key: String): Change {
        val (_, component, property) = parse(key)
        return when {
            component == CHILD || property == ADDED -> Change.ADDED
            property == REMOVED -> Change.REMOVED
            property == ORDER -> Change.REORDERED
            else -> Change.VALUE
        }
    }

    /**
     * A readable name for [key]: `Post › Transform › scale`. Ordinals show only when they tell same-named items
     * apart (`#0` is dropped); the GameObject's own fields show without a component. An added or removed object or
     * component shows by its own name; an added object's is in the override's [value]. A changed order shows as the
     * `children` of their parent.
     */
    fun label(key: String, value: JsonElement? = null): String {
        val (path, component, property) = parse(key)
        val nodes = if (path.isEmpty()) emptyList() else path.split('/').map(::withoutFirstOrdinal)
        if (component == CHILD) {
            return (nodes + (value?.let { AddedChild.of(it).node.savedName } ?: property)).joinToString(" › ")
        }
        val comp = if (component == OBJECT) emptyList() else listOf(withoutFirstOrdinal(component))
        val changed = when (changeOf(key)) {
            Change.VALUE -> listOf(property)
            Change.REORDERED -> listOf(CHILDREN_LABEL)
            Change.ADDED, Change.REMOVED -> emptyList()
        }
        return (nodes + comp + changed).joinToString(" › ")
    }

    private fun withoutFirstOrdinal(segment: String) = segment.removeSuffix("#0")

    fun of(nodePath: String, component: String, property: String) = "$nodePath|$component|$property"

    /** The property [key] changes; a [key] that is a plain property name is unchanged. */
    fun propertyOf(key: String): String = key.substringAfterLast('|')

    fun parse(key: String): Triple<String, String, String> {
        val property = key.lastIndexOf('|')
        val component = key.lastIndexOf('|', property - 1)
        require(property > 0 && component >= 0) { "Invalid override key '$key'" }
        return Triple(key.substring(0, component), key.substring(component + 1, property), key.substring(property + 1))
    }
}

class PrefabUpdateResult(val droppedOverrides: List<String>)

class PrefabService(private val serializer: Serializer) {
    private val takenOff = Collections.synchronizedMap(WeakHashMap<PrefabInstance, MutableMap<String, GameObject>>())

    fun createAsset(id: String, source: GameObject): PrefabAsset =
        PrefabAsset(id, asSaved(stripMarkers(encode(source))))

    fun instantiate(asset: PrefabAsset, overrides: Map<String, JsonElement> = emptyMap()): GameObject {
        val go = decode(PrefabMerge(asset.template, overrides).result)
        go.generateUid()
        setGuids(go, go.guid, addedGuids(overrides.keys))
        go.initComponents()
        val marker = PrefabInstance(asset.id, overrides.toMutableMap(), asset.hash)
        go.attachComponent(marker)
        marker.init(go)
        return go
    }

    /**
     * Reads only: the stored [PrefabInstance.overrides] are left as they are. The template is compared as it would be
     * saved now, so a prefab file written by an older version adds no overrides.
     */
    fun liveOverrides(instance: GameObject, asset: PrefabAsset): Map<String, JsonElement> {
        val out = LinkedHashMap<String, JsonElement>()
        val base = savedNow(asset)
        val current = referenced(encode(instance))
        val guids = PrefabNodeMatch.descendants(current).mapTo(HashSet()) { it.savedGuid }
        diff(base, current, "", PrefabNodeMatch(instance.guid, base, guids), out)
        return out
    }

    private fun savedNow(asset: PrefabAsset): JsonObject {
        val version = ComponentRegistry.version
        asset.savedNow?.takeIf { it.first == version }?.let { return it.second }
        return referenced(encode(decode(asset.template))).also { asset.savedNow = version to it }
    }

    fun captureOverrides(instance: GameObject, asset: PrefabAsset): Map<String, JsonElement> {
        val out = liveOverrides(instance, asset)
        val marker = instance.marker()
        marker.overrides.apply { clear(); putAll(out) }
        marker.templateHash = asset.hash
        return out
    }

    /** Pure: nothing is saved and no instance changes. Keys the instance does not override are ignored. */
    fun applyOverrides(asset: PrefabAsset, instance: GameObject, keys: Collection<String>): PrefabAsset {
        val live = liveOverrides(instance, asset).filterKeys { it in keys }
        return PrefabAsset(asset.id, asSaved(stripMarkers(PrefabMerge(asset.template, live).result)))
    }

    /**
     * Same guids as the template, fresh session ids, components initialised, no [PrefabInstance] marker. [createAsset]
     * on the result gives the template back.
     */
    fun decodeTemplate(asset: PrefabAsset): GameObject {
        val go = decode(asset.template)
        fun init(node: GameObject) {
            node.components.forEach { it.generateId(); it.init(node) }
            node.children.forEach { it.parent = node; init(it) }
        }
        init(go)
        return go
    }

    /**
     * Nothing when the instance's marker already has [asset]'s hash; a marker without a hash (saved before hashes
     * existed) is captured against [asset] without a rebuild; otherwise the instance is rebuilt from [asset] with its
     * stored overrides. [PrefabRefreshResult.changed] is true only when the rebuilt instance differs from before.
     */
    fun refresh(instance: GameObject, asset: PrefabAsset): PrefabRefreshResult {
        val marker = instance.marker()
        when (marker.templateHash) {
            asset.hash -> return PrefabRefreshResult(false, emptyList())
            null -> {
                captureOverrides(instance, asset)
                return PrefabRefreshResult(false, emptyList())
            }
        }
        val before = content(instance)
        val result = update(instance, asset)
        return PrefabRefreshResult(content(instance) != before || result.droppedOverrides.isNotEmpty(), result.droppedOverrides)
    }

    fun restoreOverrides(instance: GameObject, overrides: Map<String, JsonElement>) {
        instance.marker().overrides.apply { clear(); putAll(overrides) }
    }

    fun revertOverride(instance: GameObject, key: String) {
        instance.marker().overrides.remove(key)
    }

    /**
     * The instance keeps its identity, uId, parent and sibling position, and so do its children the prefab still has
     * and the ones added to it. Runtime-only children (terrain scatter entities) are kept, after the others: they
     * belong to the system that spawned them.
     *
     * [capturedFrom] is the prefab the overrides were captured against, when it is known: they then follow same-named
     * siblings that changed places between it and [asset].
     */
    fun update(instance: GameObject, asset: PrefabAsset, capturedFrom: PrefabAsset? = null): PrefabUpdateResult {
        val marker = instance.marker()
        val gone = capturedFrom?.let { moveKeys(marker, it, asset) }.orEmpty()
        val merged = PrefabMerge(asset.template, marker.overrides) { ADDED_GUID + it }
        merged.dropped.forEach { marker.overrides.remove(it) }
        marker.prefabId = asset.id
        marker.templateHash = asset.hash

        val fresh = decode(merged.result)
        setGuids(fresh, instance.guid)
        val known = takenOff.getOrPut(marker) { HashMap() }
        PrefabRebuild(instance, asset.template, marker.overrides.keys, known).replaceBy(fresh)
        EcsChanges.touch()
        return PrefabUpdateResult(gone + merged.dropped)
    }

    /** Returns the keys of the objects [to] no longer has. */
    private fun moveKeys(marker: PrefabInstance, from: PrefabAsset, to: PrefabAsset): List<String> {
        val keys = PrefabKeyMove(from.template, to.template)
        val (kept, gone) = marker.overrides.toList().map { (key, value) -> Triple(key, keys.moved(key), value) }
            .partition { it.second != null }
        marker.overrides.clear()
        kept.forEach { (_, moved, value) -> moved?.let { marker.overrides[it] = value } }
        return gone.map { it.first }
    }

    private fun content(go: GameObject): JsonObject = withoutIds(referenced(stripMarkers(encode(go))))

    private fun withoutIds(node: JsonObject): JsonObject {
        val comps = node.savedComponents.map { JsonObject(it - COMPONENT_IGNORED) }
        return JsonObject(node - OBJECT_IGNORED).with(comps, node.savedChildren.map(::withoutIds))
    }

    private fun GameObject.marker(): PrefabInstance =
        components.filterIsInstance<PrefabInstance>().firstOrNull()
            ?: error("GameObject '$name' is not a prefab instance")

    private fun encode(go: GameObject): JsonObject =
        serializer.json.encodeToJsonElement(GameObject.serializer(), go) as JsonObject

    private fun decode(json: JsonObject): GameObject =
        serializer.json.decodeFromJsonElement(GameObject.serializer(), serializer.assetPaths.absoluteJson(json))

    private fun referenced(node: JsonObject): JsonObject = serializer.assetPaths.relativizeJson(node) as JsonObject

    private fun asSaved(node: JsonObject): JsonObject = serializer.assetPaths.referenceJson(node) as JsonObject

    /** A path and a GUID, or two paths, that name the same file are equal: a file can move, go missing or come back. */
    private fun changed(base: JsonObject, current: JsonObject, ignored: Set<String>): Map<String, JsonElement> {
        val differing = current.filter { (key, value) -> key !in ignored && base[key] != value }
        return differing.filter { (key, value) ->
            val old = base[key]
            old == null || asSaved(JsonObject(mapOf(key to old))) != asSaved(JsonObject(mapOf(key to value)))
        }
    }

    /** [root]'s descendants get their guid in the instance [rootGuid]; an added child and all under it keep theirs. */
    private fun setGuids(root: GameObject, rootGuid: String, added: Set<String> = emptySet()) {
        fun set(go: GameObject, parent: GameObject, keep: Boolean) {
            val own = go.guid
            val kept = keep || own.startsWith(ADDED_GUID) || own in added
            go.generateUid()
            go.guid = if (kept) own else instanceChildGuid(rootGuid, own)
            go.parent = parent
            go.children.forEach { set(it, go, kept) }
        }
        root.children.forEach { set(it, root, false) }
    }

    private fun addedGuids(keys: Set<String>): Set<String> =
        keys.map(PrefabOverrideKey::parse).filter { it.second == PrefabOverrideKey.CHILD }.mapTo(HashSet()) { it.third }

    private fun stripMarkers(node: JsonObject): JsonObject =
        node.with(node.savedComponents.filterNot(::isMarker), node.savedChildren.map(::stripMarkers))

    private fun isMarker(component: JsonObject) = component.componentType == "PrefabInstance"

    private fun diff(
        base: JsonObject,
        current: JsonObject,
        path: String,
        nodes: PrefabNodeMatch,
        out: MutableMap<String, JsonElement>,
    ) {
        changed(base, current, OBJECT_IGNORED).forEach { (k, v) ->
            out[PrefabOverrideKey.of(path, PrefabOverrideKey.OBJECT, k)] = v
        }
        diffComponents(base, current, path, out)

        val baseKids = keyed(base.savedChildren) { it.savedName }
        val kids = current.savedChildren
        val paired = nodes.pair(baseKids.map { it.second }, kids, { it.savedGuid }, { it.savedName })
        baseKids.zip(paired).forEach { (keyedBase, kid) ->
            val (key, baseKid) = keyedBase
            val kidPath = childPath(path, key)
            if (kid != null) {
                diff(baseKid, kid, kidPath, nodes, out)
            } else {
                val removed = PrefabOverrideKey.of(kidPath, PrefabOverrideKey.OBJECT, PrefabOverrideKey.REMOVED)
                out[removed] = JsonPrimitive(baseKid.savedGuid)
            }
        }
        val templates = baseKids.map { it.second.savedGuid }
        val templateGuids = HashMap<String, String>()
        paired.forEachIndexed { i, kid -> if (kid != null) templateGuids[kid.savedGuid] = templates[i] }
        val order = PrefabChildOrder(kids, kids.map { templateGuids[it.savedGuid] })
        order.changedFrom(templates)?.let {
            out[PrefabOverrideKey.of(path, PrefabOverrideKey.OBJECT, PrefabOverrideKey.ORDER)] = it
        }
        order.added().forEach {
            out[PrefabOverrideKey.of(path, PrefabOverrideKey.CHILD, it.node.savedGuid)] = it.toJson()
        }
    }

    private fun diffComponents(
        base: JsonObject,
        current: JsonObject,
        path: String,
        out: MutableMap<String, JsonElement>,
    ) {
        val baseComps = keyed(base.savedComponents) { it.componentType }.toMap()
        val comps = keyed(current.savedComponents.filterNot(::isMarker)) { it.componentType }.toMap()
        comps.forEach { (key, comp) ->
            val known = baseComps[key]
            if (known == null) {
                out[PrefabOverrideKey.of(path, key, PrefabOverrideKey.ADDED)] = comp
            } else {
                changed(known, comp, COMPONENT_IGNORED).forEach { (k, v) ->
                    out[PrefabOverrideKey.of(path, key, k)] = v
                }
            }
        }
        (baseComps.keys - comps.keys).forEach {
            out[PrefabOverrideKey.of(path, it, PrefabOverrideKey.REMOVED)] = JsonPrimitive(true)
        }
    }
}

private val OBJECT_IGNORED = setOf("uId", "guid", "isDead", "children", "components")
private val COMPONENT_IGNORED = setOf("uId")
private const val HASH_BYTES = 8

internal fun instanceChildGuid(rootGuid: String, templateGuid: String): String =
    UUID.nameUUIDFromBytes("$rootGuid/$templateGuid".toByteArray()).toString().replace("-", "")
