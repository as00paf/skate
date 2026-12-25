package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.serialization.array
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.removeComponent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest
import java.util.UUID

/**
 * [template] is what the `.prefab` file holds: its references are GUIDs and `engine:` names, never paths of this
 * machine. [PrefabService] looks them up each time it builds objects from it.
 */
class PrefabAsset(val id: String, val template: JsonObject) {
    /**
     * An instance stamped with another hash was captured against an older prefab. It is the same wherever the project
     * folder is, and whether or not the files the prefab references exist.
     */
    val hash: String by lazy { hashOf(template) }

    /** The hash older versions stamped: the template with the absolute paths its references had. */
    @Volatile
    internal var pathHash: String? = null

    @Volatile
    internal var savedNow: Pair<Int, JsonObject>? = null
}

private fun hashOf(template: JsonElement): String =
    MessageDigest.getInstance("SHA-256").digest(template.toString().toByteArray())
        .take(HASH_BYTES).joinToString("") { "%02x".format(it) }

class PrefabRefreshResult(val changed: Boolean, val droppedOverrides: List<String>)

/**
 * Override addressing: `nodePath|component|property`.
 * - nodePath: `""` for the root, otherwise `name#ordinal` segments joined by `/` (ordinal among same-named siblings).
 * - component: `TypeName#ordinal` (ordinal among components of that type), or [OBJECT] for the GameObject's own fields.
 * - property: top-level serialized property name.
 */
object PrefabOverrideKey {
    const val OBJECT = "@object"

    /**
     * A readable name for [key]: `Post › Transform › scale`. Ordinals show only when they tell same-named items
     * apart (`#0` is dropped); the GameObject's own fields show without a component.
     */
    fun label(key: String): String {
        val (path, component, property) = parse(key)
        val nodes = if (path.isEmpty()) emptyList() else path.split('/').map(::withoutFirstOrdinal)
        val comp = if (component == OBJECT) emptyList() else listOf(withoutFirstOrdinal(component))
        return (nodes + comp + property).joinToString(" › ")
    }

    private fun withoutFirstOrdinal(segment: String) = segment.removeSuffix("#0")

    fun of(nodePath: String, component: String, property: String) = "$nodePath|$component|$property"
    fun parse(key: String): Triple<String, String, String> {
        val p = key.split('|')
        require(p.size == 3) { "Invalid override key '$key'" }
        return Triple(p[0], p[1], p[2])
    }
}

class PrefabUpdateResult(val droppedOverrides: List<String>)

class PrefabService(private val serializer: Serializer) {

    fun createAsset(id: String, source: GameObject): PrefabAsset =
        PrefabAsset(id, asSaved(stripMarkers(encode(source))))

    fun instantiate(asset: PrefabAsset, overrides: Map<String, JsonElement> = emptyMap()): GameObject {
        val (json, _) = merge(asset.template, overrides)
        val go = decode(json)
        initTree(go)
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
        diff(savedNow(asset), referenced(stripMarkers(encode(instance))), "", out)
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
        return PrefabAsset(asset.id, asSaved(merge(asset.template, live).first))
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
     * Nothing when the instance's marker already has [asset]'s hash (an older version's is replaced); a marker
     * without a hash (saved before hashes existed) is captured against [asset] without a rebuild; otherwise the
     * instance is rebuilt from [asset] with its stored overrides. [PrefabRefreshResult.changed] is true only when the
     * rebuilt instance differs from before.
     */
    fun refresh(instance: GameObject, asset: PrefabAsset): PrefabRefreshResult {
        val marker = instance.marker()
        when (marker.templateHash) {
            asset.hash -> return PrefabRefreshResult(false, emptyList())
            null -> {
                captureOverrides(instance, asset)
                return PrefabRefreshResult(false, emptyList())
            }
            pathHash(asset) -> {
                marker.templateHash = asset.hash
                return PrefabRefreshResult(false, emptyList())
            }
        }
        val before = content(instance)
        val result = update(instance, asset)
        return PrefabRefreshResult(content(instance) != before || result.droppedOverrides.isNotEmpty(), result.droppedOverrides)
    }

    private fun pathHash(asset: PrefabAsset): String =
        asset.pathHash ?: hashOf(serializer.assetPaths.absoluteJson(asset.template)).also { asset.pathHash = it }

    fun restoreOverrides(instance: GameObject, overrides: Map<String, JsonElement>) {
        instance.marker().overrides.apply { clear(); putAll(overrides) }
    }

    fun revertOverride(instance: GameObject, key: String) {
        instance.marker().overrides.remove(key)
    }

    /**
     * The instance keeps its identity, uId, parent and sibling position. Runtime-only children (terrain scatter
     * entities) are kept, after the rebuilt ones: they belong to the system that spawned them.
     */
    fun update(instance: GameObject, asset: PrefabAsset): PrefabUpdateResult {
        val marker = instance.marker()
        val (json, dropped) = merge(asset.template, marker.overrides)
        dropped.forEach { marker.overrides.remove(it) }
        marker.prefabId = asset.id
        marker.templateHash = asset.hash

        val fresh = decode(json)
        initTree(fresh, rootGuid = instance.guid)

        val runtimeOnly = instance.children.filter { it.isRuntimeOnly }
        instance.children.filterNot { it.isRuntimeOnly }.forEach { it.destroy(); instance.removeChild(it) }
        runtimeOnly.forEach(instance::removeChild)
        instance.components.filter { it !== marker }.forEach {
            it.destroy()
            instance.removeComponent(it)
        }

        instance.name = fresh.name
        instance.tag = fresh.tag
        instance.isEnabled = fresh.isEnabled
        instance.isVisible = fresh.isVisible
        instance.isLocked = fresh.isLocked
        fresh.components.forEach {
            instance.attachComponent(it)
            it.init(instance)
        }
        fresh.children.toList().forEach { instance.addChild(it) }
        runtimeOnly.forEach { instance.addChild(it) }
        EcsChanges.touch()
        return PrefabUpdateResult(dropped)
    }

    private fun content(go: GameObject): JsonObject = withoutIds(referenced(stripMarkers(encode(go))))

    private fun withoutIds(node: JsonObject): JsonObject {
        val comps = components(node).map { JsonObject(it - COMPONENT_IGNORED) }
        val kids = children(node).map(::withoutIds)
        return JsonObject(node - OBJECT_IGNORED + mapOf("components" to JsonArray(comps), "children" to JsonArray(kids)))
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

    private fun initTree(go: GameObject, rootGuid: String? = null) {
        go.generateUid()
        if (rootGuid != null) go.guid = rootGuid
        go.components.forEach { it.generateId(); it.init(go) }
        go.children.forEach { initChild(it, go, go.guid) }
    }

    private fun initChild(go: GameObject, parent: GameObject, rootGuid: String) {
        val templateGuid = go.guid
        go.generateUid()
        go.guid = instanceChildGuid(rootGuid, templateGuid)
        go.parent = parent
        go.components.forEach { it.generateId(); it.init(go) }
        go.children.forEach { initChild(it, go, rootGuid) }
    }

    private fun typeName(component: JsonObject) =
        component[TYPE_KEY]?.jsonPrimitive?.content?.substringAfterLast('.') ?: "Component"

    private fun components(node: JsonObject): List<JsonObject> =
        node.array("components").orEmpty().map { it.jsonObject }

    private fun children(node: JsonObject): List<JsonObject> =
        node.array("children").orEmpty().map { it.jsonObject }

    private fun keyed(items: List<JsonObject>, keyOf: (JsonObject) -> String): List<Pair<String, JsonObject>> {
        val counts = HashMap<String, Int>()
        return items.map {
            val k = keyOf(it)
            val n = counts.getOrDefault(k, 0)
            counts[k] = n + 1
            "$k#$n" to it
        }
    }

    private fun nodeName(n: JsonObject) = n["name"]?.jsonPrimitive?.content ?: ""

    private fun stripMarkers(node: JsonObject): JsonObject {
        val comps = components(node).filter { typeName(it) != "PrefabInstance" }
        val kids = children(node).map { stripMarkers(it) }
        return JsonObject(node + mapOf("components" to JsonArray(comps), "children" to JsonArray(kids)))
    }

    private fun diff(base: JsonObject, current: JsonObject, path: String, out: MutableMap<String, JsonElement>) {
        changed(base, current, OBJECT_IGNORED).forEach { (k, v) ->
            out[PrefabOverrideKey.of(path, PrefabOverrideKey.OBJECT, k)] = v
        }
        val baseComps = keyed(components(base), ::typeName).toMap()
        for ((ck, comp) in keyed(components(current), ::typeName)) {
            val b = baseComps[ck] ?: continue
            changed(b, comp, COMPONENT_IGNORED).forEach { (k, v) -> out[PrefabOverrideKey.of(path, ck, k)] = v }
        }
        val baseKids = keyed(children(base), ::nodeName).toMap()
        for ((nk, kid) in keyed(children(current), ::nodeName)) {
            val b = baseKids[nk] ?: continue
            diff(b, kid, if (path.isEmpty()) nk else "$path/$nk", out)
        }
    }

    private fun merge(template: JsonObject, overrides: Map<String, JsonElement>): Pair<JsonObject, List<String>> {
        val unused = overrides.keys.toMutableSet()
        val parsed = overrides.entries.groupBy({ PrefabOverrideKey.parse(it.key).first }) { it }

        fun walk(node: JsonObject, path: String): JsonObject {
            val here = parsed[path].orEmpty()
            val props = LinkedHashMap<String, JsonElement>(node)
            here.filter { PrefabOverrideKey.parse(it.key).second == PrefabOverrideKey.OBJECT }.forEach {
                props[PrefabOverrideKey.parse(it.key).third] = it.value
                unused.remove(it.key)
            }
            val comps = keyed(components(node), ::typeName).map { (ck, comp) ->
                val cp = LinkedHashMap<String, JsonElement>(comp)
                here.filter { PrefabOverrideKey.parse(it.key).second == ck }.forEach {
                    cp[PrefabOverrideKey.parse(it.key).third] = it.value
                    unused.remove(it.key)
                }
                JsonObject(cp)
            }
            val kids = keyed(children(node), ::nodeName).map { (nk, kid) ->
                walk(kid, if (path.isEmpty()) nk else "$path/$nk")
            }
            props["components"] = JsonArray(comps)
            props["children"] = JsonArray(kids)
            return JsonObject(props)
        }

        return walk(template, "") to unused.toList()
    }
}

private val OBJECT_IGNORED = setOf("uId", "guid", "isDead", "children", "components")
private val COMPONENT_IGNORED = setOf("uId")
private const val TYPE_KEY = "type"
private const val HASH_BYTES = 8

internal fun instanceChildGuid(rootGuid: String, templateGuid: String): String =
    UUID.nameUUIDFromBytes("$rootGuid/$templateGuid".toByteArray()).toString().replace("-", "")
