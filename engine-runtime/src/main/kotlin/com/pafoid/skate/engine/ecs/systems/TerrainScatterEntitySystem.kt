package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScatterItem
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.ScatterInstance
import com.pafoid.skate.engine.terrain.scatter.ScatterItemKey
import com.pafoid.skate.engine.terrain.scatter.ScatterRecordKind
import com.pafoid.skate.engine.terrain.scatter.ScatterStateStore
import com.pafoid.skate.engine.utils.WORLD_UP
import kotlinx.serialization.json.Json
import org.joml.Quaternionf
import org.joml.Vector3f
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Null when the prefab cannot be resolved. */
fun interface ScatterPrefabResolver {
    fun instantiate(prefab: String): GameObject?

    /** Resolvers that know no prefab assets ignore [overrides]. */
    fun instantiate(prefab: String, overrides: Map<String, String>): GameObject? = instantiate(prefab)

    /**
     * Values only, without the root's Transform (scatter records hold it separately); empty when the resolver cannot
     * tell.
     */
    fun overridesOf(prefab: String, entity: GameObject): Map<String, String> = emptyMap()
}

/**
 * Prefab files, read again only when they changed since; an exported game's never do. Failures are kept as well. Any
 * thread.
 */
class PrefabTemplates(private val serializer: Serializer, private val localPath: (String) -> String) {
    private val store = PrefabStore(serializer)
    private val read = ConcurrentHashMap<String, Held>()

    private class Held(val file: File, val asset: Result<PrefabAsset>, val modified: Long, val length: Long) {
        val isUsed = AtomicBoolean()

        fun isCurrent(now: File) = file == now && now.lastModified() == modified && now.length() == length
    }

    operator fun get(prefab: String): Result<PrefabAsset> = held(prefab).asset

    /** True once per prefab and edit of it: its assets are not loaded yet, unless something else uses them. */
    fun firstUse(prefab: String): Boolean = held(prefab).isUsed.compareAndSet(false, true)

    private fun held(prefab: String): Held {
        val known = read[prefab]
        if (known != null && (isExported || known.isCurrent(File(localPath(prefab))))) return known
        return checkNotNull(read.compute(prefab) { _, other -> if (other === known) load(prefab) else other })
    }

    private val isExported: Boolean get() = serializer.assetPaths.pack?.initialized == true

    private fun load(prefab: String): Held {
        val file = File(localPath(prefab))
        val modified = file.lastModified()
        val length = file.length()
        return Held(file, runCatching { store.load(file) }, modified, length)
    }
}

/**
 * Failures are reported once per reference and the rule spawns nothing. [loadAssets] loads what
 * each new object and its children reference (models, textures, clips): without it they are never drawn. An object
 * whose assets fail to load is returned as it is. [decodeAssets] comes before it for the first object of each prefab.
 */
class PrefabFileResolver(
    serializer: Serializer,
    localPath: (String) -> String,
    private val loadAssets: (GameObject) -> Unit,
    private val templates: PrefabTemplates = PrefabTemplates(serializer, localPath),
    private val decodeAssets: (GameObject) -> Unit = {},
    private val onError: (String, Throwable) -> Unit = { _, _ -> },
) : ScatterPrefabResolver {
    private val service = PrefabService(serializer)
    private val unreadable = HashSet<String>()
    private val failedLoads = HashSet<String>()

    private fun asset(prefab: String): PrefabAsset? =
        templates[prefab].onFailure { if (unreadable.add(prefab)) onError(prefab, it) }.getOrNull()

    override fun instantiate(prefab: String): GameObject? = instantiate(prefab, emptyMap())

    override fun instantiate(prefab: String, overrides: Map<String, String>): GameObject? {
        val asset = asset(prefab) ?: return null
        val parsed = overrides.mapNotNull { (k, v) -> runCatching { k to Json.parseToJsonElement(v) }.getOrNull() }.toMap()
        return service.instantiate(asset, parsed).also { go ->
            runCatching {
                if (templates.firstUse(prefab)) decodeAssets(go)
                loadAssets(go)
            }.onFailure { if (failedLoads.add(prefab)) onError(prefab, it) }
        }
    }

    override fun overridesOf(prefab: String, entity: GameObject): Map<String, String> {
        val asset = templates[prefab].getOrNull() ?: return emptyMap()
        return service.liveOverrides(entity, asset)
            .filterKeys { !isRootTransform(it) && PrefabOverrideKey.changeOf(it) == PrefabOverrideKey.Change.VALUE }
            .mapValues { it.value.toString() }
    }

    private fun isRootTransform(key: String): Boolean {
        val (path, component, _) = PrefabOverrideKey.parse(key)
        return path.isEmpty() && component.substringBefore('#') == "Transform"
    }
}

/**
 * Runtime-only entities. Each rule keeps the `maxEntities` items nearest the camera, so loading a far chunk never
 * evicts one next to the player; without a camera, the items with the lowest random value. Gameplay changes go to
 * [ScatterStateStore].
 * @param cameraPosition world position; null on a headless server
 */
class TerrainScatterEntitySystem(
    private val resolver: ScatterPrefabResolver,
    private val spawnsPerFrame: Int = DEFAULT_SCATTER_SPAWNS_PER_FRAME,
    private val cameraPosition: () -> Vector3f? = { null },
) : System() {
    override val phase: SystemPhase get() = SystemPhase.PRE_UPDATE

    override val runsInEditMode: Boolean get() = true

    override val runsAfter = listOf(TerrainSystem::class)
    override val runsWhilePaused: Boolean get() = true

    private val terrains = query(TerrainComponent::class, includeDisabled = true)

    data class ItemKey(val entry: Int, val prefab: String, val cx: Int, val cz: Int, val key: Int)

    /** [transform] is 10 floats; [foreignChunk] is the packed chunk a foreign item rests in. */
    private class Spawn(
        val item: ScatterInstance?, val originX: Float, val originZ: Float, val transform: FloatArray?, val foreignChunk: Long?,
        val overrides: Map<String, String> = emptyMap(),
    )

    /** [baseScale] is the prefab root's own scale, which the item's scale multiplies. */
    private class Spawned(
        val go: GameObject, val baseScale: Vector3f,
        var fromRecord: Boolean = false, var overrides: Map<String, String> = emptyMap(),
    ) {
        val placedAt = Vector3f()
        val placedRotation = Vector3f()
        val placedScale = Vector3f()

        fun remember() {
            val t = go.getComponent<Transform>() ?: return
            placedAt.set(t.translation); placedRotation.set(t.rotation); placedScale.set(t.scale)
        }

        /** More than 1 cm, 0.5° or any rescale. */
        fun moved(): Boolean {
            val t = go.getComponent<Transform>() ?: return false
            return t.translation.distance(placedAt) > MOVE_EPSILON ||
                angleDelta(t.rotation.x, placedRotation.x) > TURN_EPSILON_DEGREES ||
                angleDelta(t.rotation.y, placedRotation.y) > TURN_EPSILON_DEGREES ||
                angleDelta(t.rotation.z, placedRotation.z) > TURN_EPSILON_DEGREES ||
                t.scale.distance(placedScale) > 1e-4f
        }
    }

    private class TerrainState {
        var version = Long.MIN_VALUE
        var stateVersion = Long.MIN_VALUE
        var generation = Long.MIN_VALUE
        var running = false
        val items = LinkedHashMap<ItemKey, Spawned>()
        /** Over the spawn budget, in spawn order. */
        val pending = ArrayDeque<Pair<ItemKey, Spawn>>()
        /** Not retried every frame. */
        val unresolved = HashSet<String>()
    }

    private val states = IdentityHashMap<TerrainComponent, TerrainState>()

    fun spawned(terrain: TerrainComponent): List<GameObject> = states[terrain]?.items?.values?.map { it.go } ?: emptyList()

    /**
     * After a loaded save the live entities describe the old state: they respawn and are never captured, so a moved
     * crate cannot overwrite a loaded `DESTROYED` record.
     */
    override fun update(dt: Float) {
        val seen = Collections.newSetFromMap(IdentityHashMap<TerrainComponent, Boolean>())
        var budget = spawnsPerFrame
        terrains.forEach { go ->
            val terrain = go.getComponent<TerrainComponent>() ?: return@forEach
            seen += terrain
            val state = states.getOrPut(terrain) {
                terrain.runtime.setScatterCapture(this) { captureResident(terrain) }
                TerrainState()
            }
            if (!go.isEnabled || !terrain.enabled) {
                clear(go, state)
                state.version = Long.MIN_VALUE
                return@forEach
            }
            val running = scene.isRunning
            if (running != state.running) {
                state.running = running
                state.items.values.forEach { s ->
                    s.go.getComponent<ScatterItem>()?.let { it.store = storeOf(terrain, running); it.generation = terrain.runtime.scatterState.generation }
                }
            }
            dropDetached(go, state)
            val store = terrain.runtime.scatterState
            if (state.generation != store.generation) {
                state.generation = store.generation
                clear(go, state)
                state.version = Long.MIN_VALUE
            }
            if (state.version != terrain.runtime.version || state.stateVersion != store.version) {
                state.version = terrain.runtime.version
                state.stateVersion = store.version
                state.unresolved.clear()
                diff(go, terrain, state)
            }
            budget = spawnPending(go, terrain, state, budget)
        }
        states.keys.removeIf { terrain -> (terrain !in seen).also { gone -> if (gone) terrain.runtime.setScatterCapture(this, null) } }
    }

    override fun destroy() {
        states.keys.forEach { it.runtime.setScatterCapture(this, null) }
        states.clear()
        super.destroy()
    }

    private fun storeOf(terrain: TerrainComponent, running: Boolean): ScatterStateStore? = if (running) terrain.runtime.scatterState else null

    /** Placement only, before records. */
    internal fun wanted(terrain: TerrainComponent): LinkedHashMap<ItemKey, ScatterInstance> {
        val entries = terrain.runtime.generator?.scatterEntries ?: return LinkedHashMap()
        val byEntry = HashMap<Int, MutableList<Triple<Int, Int, ScatterInstance>>>()
        terrain.runtime.chunks.forEach { chunk ->
            chunk.scatter.forEach { item ->
                val rule = entries.getOrNull(item.rule)?.rule ?: return@forEach
                if (rule.prefab.isBlank() || rule.maxEntities <= 0) return@forEach
                byEntry.getOrPut(item.rule) { ArrayList() } += Triple(chunk.cx, chunk.cz, item)
            }
        }
        val out = LinkedHashMap<ItemKey, ScatterInstance>()
        val camera = cameraPosition()?.let { world ->
            val origin = terrain.gameObject?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f()
            floatArrayOf(world.x - origin.x, world.z - origin.z)
        }
        val order = compareBy<Triple<Int, Int, ScatterInstance>>(
            { t -> camera?.let { c -> (t.third.x - c[0]).let { it * it } + (t.third.z - c[1]).let { it * it } } ?: 0f },
            { it.third.random }, { it.second }, { it.first }, { it.third.key },
        )
        byEntry.keys.sorted().forEach { index ->
            val rule = entries[index].rule
            byEntry.getValue(index)
                .sortedWith(order)
                .take(rule.maxEntities)
                .forEach { (cx, cz, item) -> out[ItemKey(index, rule.prefab, cx, cz, item.key)] = item }
        }
        return out
    }

    /**
     * Destroyed, taken and moved-out items dropped, changed ones at their recorded transform, plus foreign items
     * resting in resident chunks.
     */
    private fun spawns(terrain: TerrainComponent): LinkedHashMap<ItemKey, Spawn> {
        val runtime = terrain.runtime
        val store = runtime.scatterState
        val entries = runtime.generator?.scatterEntries ?: return LinkedHashMap()
        val out = LinkedHashMap<ItemKey, Spawn>()
        wanted(terrain).forEach { (key, item) ->
            val record = if (store.chunkCount == 0) null else store.record(ScatterItemKey(entries[key.entry].rule.id, key.cx, key.cz, key.key))
            when (record?.kind) {
                null -> out[key] = Spawn(item, item.x, item.z, null, null)
                ScatterRecordKind.CHANGED -> out[key] = Spawn(item, item.x, item.z, record.transform, null, record.overrides)
                else -> {}
            }
        }
        if (store.chunkCount == 0) return out
        for ((packed, delta) in store.deltas()) {
            if (delta.foreign.isEmpty()) continue
            if (runtime.chunk(ScatterStateStore.cx(packed), ScatterStateStore.cz(packed)) == null) continue
            for (f in delta.foreign) {
                val entry = entries.indexOfFirst { it.rule.id == f.key.ruleId }
                if (entry < 0) continue
                out[ItemKey(entry, f.prefab, f.key.cx, f.key.cz, f.key.ordinal)] = Spawn(null, f.originX, f.originZ, f.transform, packed, f.overrides)
            }
        }
        return out
    }

    private fun diff(go: GameObject, terrain: TerrainComponent, state: TerrainState) {
        val wanted = spawns(terrain)
        val entries = terrain.runtime.generator?.scatterEntries
        state.items.entries.removeIf { (key, spawned) ->
            val spawn = wanted[key]
            if (spawn == null) {
                capture(go, terrain, key, spawned)
                despawn(go, spawned.go)
            } else if (spawn.item != null && spawn.transform == null && !spawned.moved()) {
                placeScatterEntity(spawned.go, spawn.item, entries?.getOrNull(key.entry)?.rule?.alignToNormal ?: 0f, spawned.baseScale)
                spawned.remember()
            }
            spawn == null
        }
        state.pending.clear()
        wanted.forEach { (key, spawn) -> if (key !in state.items) state.pending.addLast(key to spawn) }
    }

    /**
     * For a save made while their chunks are loaded. Recorded items then count as spawned from their record, so only
     * later changes record again. An item moved to another chunk is a foreign item there, so destroying it must clear
     * that.
     */
    fun captureResident(terrain: TerrainComponent) {
        val state = states[terrain] ?: return
        val go = terrain.gameObject ?: return
        val layout = terrain.runtime.layout
        state.items.forEach { (key, spawned) ->
            when (capture(go, terrain, key, spawned)) {
                Captured.NOTHING -> return@forEach
                Captured.STATE -> {}
                Captured.TRANSFORM -> {
                    spawned.fromRecord = true
                    val item = spawned.go.getComponent<ScatterItem>()
                    val t = spawned.go.getComponent<Transform>()
                    if (item != null && t != null && layout != null) {
                        val itemKey = item.key
                        val cx = layout.chunkX(t.translation.x)
                        val cz = layout.chunkZ(t.translation.z)
                        item.foreignChunk = if (itemKey == null || (cx == itemKey.cx && cz == itemKey.cz)) null else ScatterStateStore.pack(cx, cz)
                    }
                }
            }
            spawned.overrides = resolver.overridesOf(key.prefab, spawned.go)
            spawned.remember()
        }
    }

    private enum class Captured { NOTHING, STATE, TRANSFORM }

    /**
     * Called when the entity leaves with its chunk. Untouched items record nothing, so an existing record stays. An
     * entity that a loaded save or a new world superseded records nothing either.
     */
    private fun capture(go: GameObject, terrain: TerrainComponent, key: ItemKey, spawned: Spawned): Captured {
        val item = spawned.go.getComponent<ScatterItem>() ?: return Captured.NOTHING
        val store = item.store ?: return Captured.NOTHING
        val itemKey = item.key ?: return Captured.NOTHING
        if (!item.isRecording || store.generation != item.generation || spawned.go.isDead || spawned.go.parent !== go) return Captured.NOTHING
        val overrides = resolver.overridesOf(key.prefab, spawned.go)
        val moved = spawned.moved()
        if (!moved && overrides == spawned.overrides) return Captured.NOTHING
        if (!moved && !spawned.fromRecord && item.foreignChunk == null) {
            store.change(itemKey, item.originX, item.originZ, null, overrides, terrain.runtime.stateTime)
            return Captured.STATE
        }
        val layout = terrain.runtime.layout ?: return Captured.NOTHING
        val t = spawned.go.getComponent<Transform>() ?: return Captured.NOTHING
        val q = t.orientation
        val transform = floatArrayOf(
            t.translation.x, t.translation.y, t.translation.z,
            q.x(), q.y(), q.z(), q.w(),
            t.scale.x, t.scale.y, t.scale.z,
        )
        store.move(
            itemKey, key.prefab, item.originX, item.originZ,
            layout.chunkX(t.translation.x), layout.chunkZ(t.translation.z), transform, overrides, terrain.runtime.stateTime,
        )
        return Captured.TRANSFORM
    }

    private fun spawnPending(go: GameObject, terrain: TerrainComponent, state: TerrainState, budget: Int): Int {
        var left = budget
        val entries = terrain.runtime.generator?.scatterEntries
        while (left > 0 && state.pending.isNotEmpty()) {
            val (key, spawn) = state.pending.removeFirst()
            if (key.prefab in state.unresolved) continue
            val entity = if (spawn.overrides.isEmpty()) resolver.instantiate(key.prefab)
            else resolver.instantiate(key.prefab, spawn.overrides)
            if (entity == null) {
                state.unresolved += key.prefab
                continue
            }
            entity.isRuntimeOnly = true
            val transform = entity.getComponent<Transform>()
                ?: Transform().also {
                    entity.attachComponent(it, index = 0)
                    it.init(entity)
                }
            val spawned = Spawned(entity, Vector3f(transform.scale), spawn.transform != null, spawn.overrides)
            val rule = entries?.getOrNull(key.entry)?.rule
            if (spawn.transform != null) applyRecordedTransform(transform, spawn.transform)
            else if (spawn.item != null) placeScatterEntity(entity, spawn.item, rule?.alignToNormal ?: 0f, spawned.baseScale)
            spawned.remember()
            ScatterItem.of(entity).bind(
                ScatterItemKey(rule?.id ?: "", key.cx, key.cz, key.key), key.prefab, spawn.originX, spawn.originZ,
                spawn.foreignChunk, storeOf(terrain, state.running), terrain.runtime::stateTime,
            )
            go.addChild(entity)
            state.items[key] = spawned
            left--
        }
        return left
    }

    /**
     * Entities taken out by gameplay or undo are forgotten, not respawned; while running, one moved elsewhere without
     * [ScatterItem.detach] is recorded as taken.
     */
    private fun dropDetached(go: GameObject, state: TerrainState) {
        state.items.values.removeIf { s ->
            val gone = s.go.parent !== go || s.go.isDead
            if (gone && !s.go.isDead) s.go.getComponent<ScatterItem>()?.let { if (it.isRecording) it.detachRecordOnly() }
            gone
        }
    }

    private fun clear(go: GameObject, state: TerrainState) {
        state.items.values.forEach { despawn(go, it.go) }
        state.items.clear()
        state.pending.clear()
    }

    private fun despawn(parent: GameObject, entity: GameObject) {
        entity.getComponent<ScatterItem>()?.released = true
        if (entity.parent === parent) parent.removeChild(entity)
        entity.destroy()
    }

    private companion object {
        const val MOVE_EPSILON = 0.01f
        const val TURN_EPSILON_DEGREES = 0.5f

        fun angleDelta(a: Float, b: Float): Float {
            val d = ((a - b) % 360f + 360f) % 360f
            return minOf(d, 360f - d)
        }

        /** Quaternion is xyzw. */
        fun applyRecordedTransform(t: Transform, f: FloatArray) {
            t.translation.set(f[0], f[1], f[2])
            t.setOrientation(Quaternionf(f[3], f[4], f[5], f[6]))
            t.scale.set(f[7], f[8], f[9])
        }
    }
}

const val DEFAULT_SCATTER_SPAWNS_PER_FRAME = 32

/** [baseScale] is the prefab root's own scale; [alignToNormal] tilts it towards the ground normal. */
internal fun placeScatterEntity(entity: GameObject, item: ScatterInstance, alignToNormal: Float, baseScale: Vector3f) {
    val t = entity.getComponent<Transform>() ?: return
    t.translation.set(item.x, item.y, item.z)
    val tilt = Quaternionf().rotationTo(WORLD_UP, Vector3f(item.nx, item.ny, item.nz).normalize())
    val q = Quaternionf().slerp(tilt, alignToNormal.coerceIn(0f, 1f)).rotateY(item.yaw)
    t.setOrientation(q)
    t.scale.set(baseScale).mul(item.scale)
}
