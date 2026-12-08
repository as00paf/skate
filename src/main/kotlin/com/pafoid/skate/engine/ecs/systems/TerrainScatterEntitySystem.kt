package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScatterItem
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabAsset
import com.pafoid.skate.engine.ecs.prefab.PrefabOverrideKey
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.ScatterInstance
import com.pafoid.skate.engine.terrain.scatter.ScatterItemKey
import com.pafoid.skate.engine.terrain.scatter.ScatterRecordKind
import com.pafoid.skate.engine.terrain.scatter.ScatterStateStore
import com.pafoid.skate.engine.utils.WORLD_UP
import com.pafoid.skate.engine.utils.toDegreesF
import org.joml.Quaternionf
import org.joml.Vector3f
import java.io.File
import java.util.IdentityHashMap
import kotlinx.serialization.json.Json

/** Makes a fresh entity tree for a scatter rule's `prefab` reference; null when it cannot be resolved. */
fun interface ScatterPrefabResolver {
    fun instantiate(prefab: String): GameObject?

    /**
     * [prefab]'s entity with recorded [overrides] (prefab override key → JSON text, ECS-38) applied. Resolvers that
     * know no prefab assets ignore them.
     */
    fun instantiate(prefab: String, overrides: Map<String, String>): GameObject? = instantiate(prefab)

    /**
     * What [entity] (made by [instantiate]) now changes from its prefab, as override key → JSON text, leaving out the
     * root's Transform (scatter records hold it separately). Reads only; empty when the resolver cannot tell.
     */
    fun overridesOf(prefab: String, entity: GameObject): Map<String, String> = emptyMap()
}

/**
 * Resolves a prefab reference as a `.prefab` path (project-relative or packed) through [localPath], caching each
 * template. Failures are reported once per reference through [onError] and the rule spawns nothing.
 */
class PrefabFileResolver(
    serializer: Serializer,
    private val localPath: (String) -> String,
    private val onError: (String, Throwable) -> Unit = { _, _ -> },
) : ScatterPrefabResolver {
    private val store = PrefabStore(serializer)
    private val service = PrefabService(serializer)
    private val assets = HashMap<String, PrefabAsset?>()

    private fun asset(prefab: String): PrefabAsset? = assets.getOrPut(prefab) {
        runCatching { store.load(File(localPath(prefab))) }.onFailure { onError(prefab, it) }.getOrNull()
    }

    override fun instantiate(prefab: String): GameObject? = instantiate(prefab, emptyMap())

    override fun instantiate(prefab: String, overrides: Map<String, String>): GameObject? {
        val asset = asset(prefab) ?: return null
        val parsed = overrides.mapNotNull { (k, v) -> runCatching { k to Json.parseToJsonElement(v) }.getOrNull() }.toMap()
        return service.instantiate(asset, parsed)
    }

    override fun overridesOf(prefab: String, entity: GameObject): Map<String, String> {
        val asset = assets[prefab] ?: return emptyMap()
        return service.liveOverrides(entity, asset)
            .filterKeys { !isRootTransform(it) }
            .mapValues { it.value.toString() }
    }

    private fun isRootTransform(key: String): Boolean {
        val (path, component, _) = PrefabOverrideKey.parse(key)
        return path.isEmpty() && component.substringBefore('#') == "Transform"
    }
}

/**
 * Spawns the items of prefab scatter rules (REN-28 §7, `ScatterRule.prefab`) as entities under their terrain
 * (ECS-19). They are runtime-only ([GameObject.isRuntimeOnly]): never saved, hidden from the hierarchy, and rebuilt
 * from the terrain's chunks. Each rule keeps at most `maxEntities` items: the ones with the lowest per-item random
 * value, so the kept items spread over the whole terrain and the choice does not depend on chunk order.
 *
 * Items follow chunk changes: when the terrain's runtime version or its scatter state changes, the wanted set is
 * recomputed and diffed by (rule, chunk, item key). Items still wanted keep their entity and state; the others are
 * removed; new ones are spawned, at most [spawnsPerFrame] per frame.
 *
 * Remembered state (REN-28 §15.10.3, REN-68): every entity carries a [ScatterItem]. While the scene runs, destroying
 * it, [ScatterItem.detach] or taking it out of the terrain records `DESTROYED` / `TAKEN` in the terrain's
 * [ScatterStateStore], and an entity moved by gameplay is captured when it despawns (`CHANGED`, or `MOVED_OUT` plus a
 * foreign item in the chunk it rests in). Spawning reads the store: recorded items are not spawned from placement,
 * changed and foreign ones spawn at their recorded transform. Records also carry what the entity changes from its
 * prefab (`PrefabService.liveOverrides` through [ScatterPrefabResolver.overridesOf], ECS-38), re-applied on spawn.
 *
 * Terrains ignore their Transform's rotation and scale, and items are placed in terrain-local metres, so a scattered
 * terrain's object should keep rotation 0 and scale 1.
 */
class TerrainScatterEntitySystem(
    private val resolver: ScatterPrefabResolver,
    private val spawnsPerFrame: Int = DEFAULT_SCATTER_SPAWNS_PER_FRAME,
) : System(priority = ExecutionPriority.EARLY) {
    override val runsAfter = listOf(TerrainSystem::class)
    override val runsWhilePaused: Boolean get() = true

    private val terrains = query(TerrainComponent::class, includeDisabled = true)

    /** One placed item: entry index in the generator's scatter entries, the prefab it uses, chunk and item key. */
    data class ItemKey(val entry: Int, val prefab: String, val cx: Int, val cz: Int, val key: Int)

    /**
     * What to spawn for an item: from placement ([item]), or from a record ([transform], 10 floats) for changed and
     * foreign items. [foreignChunk] is the packed chunk a foreign item rests in.
     */
    private class Spawn(
        val item: ScatterInstance?, val originX: Float, val originZ: Float, val transform: FloatArray?, val foreignChunk: Long?,
        val overrides: Map<String, String> = emptyMap(),
    )

    /**
     * A spawned item, the prefab root's own scale (which the item's scale multiplies) and the transform it got.
     * [fromRecord]: it spawned at a recorded transform; [overrides]: the recorded component state it spawned with.
     */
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

        /** Moved by gameplay since spawned (> 1 cm, > 0.5°, or rescaled). */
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
        /** Wanted but not spawned yet (spawn budget), in spawn order. */
        val pending = ArrayDeque<Pair<ItemKey, Spawn>>()
        /** Prefabs that failed to resolve this version: not retried every frame. */
        val unresolved = HashSet<String>()
    }

    private val states = IdentityHashMap<TerrainComponent, TerrainState>()

    /** Entities currently spawned for [terrain] (tests, stats). */
    fun spawned(terrain: TerrainComponent): List<GameObject> = states[terrain]?.items?.values?.map { it.go } ?: emptyList()

    override fun update(dt: Float) {
        val seen = java.util.Collections.newSetFromMap(IdentityHashMap<TerrainComponent, Boolean>())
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
                // A loaded save or a new world replaced the state: live entities describe the old one. They are
                // respawned from the new state, never captured into it (a moved crate must not overwrite a loaded
                // DESTROYED record).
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
        // Terrains removed from the scene (or a scene replaced on Stop): forget them; their children went with them.
        states.keys.removeIf { terrain -> (terrain !in seen).also { gone -> if (gone) terrain.runtime.setScatterCapture(this, null) } }
    }

    override fun destroy() {
        states.keys.forEach { it.runtime.setScatterCapture(this, null) }
        states.clear()
        super.destroy()
    }

    private fun storeOf(terrain: TerrainComponent, running: Boolean): ScatterStateStore? = if (running) terrain.runtime.scatterState else null

    /** Items the terrain's chunks want now, capped per rule, keyed for diffing (placement only, before records). */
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
        byEntry.keys.sorted().forEach { index ->
            val rule = entries[index].rule
            byEntry.getValue(index)
                .sortedWith(compareBy({ it.third.random }, { it.second }, { it.first }, { it.third.key }))
                .take(rule.maxEntities)
                .forEach { (cx, cz, item) -> out[ItemKey(index, rule.prefab, cx, cz, item.key)] = item }
        }
        return out
    }

    /**
     * [wanted] with the terrain's records applied (REN-28 §15.10.3): destroyed, taken and moved-out items dropped,
     * changed ones at their recorded transform, plus the foreign items resting in resident chunks.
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
     * Records what gameplay changed on [terrain]'s spawned items, which stay spawned (REN-75: a save made while their
     * chunks are loaded). Each recorded item then counts as spawned from its record, so only later changes record again.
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
                        // It now rests there as a foreign item (destroying it must clear that), or at home as CHANGED
                        item.foreignChunk = if (itemKey == null || (cx == itemKey.cx && cz == itemKey.cz)) null else ScatterStateStore.pack(cx, cz)
                    }
                }
            }
            spawned.overrides = resolver.overridesOf(key.prefab, spawned.go)
            spawned.remember()
        }
    }

    /** What [capture] recorded. */
    private enum class Captured { NOTHING, STATE, TRANSFORM }

    /**
     * An entity leaving with its chunk (evict, REN-28 §15.10.3): if gameplay moved it or changed its components,
     * records where it rests now and what it changes from its prefab (ECS-38). Items untouched since they spawned
     * record nothing, so items already recorded keep their record.
     */
    private fun capture(go: GameObject, terrain: TerrainComponent, key: ItemKey, spawned: Spawned): Captured {
        val item = spawned.go.getComponent<ScatterItem>() ?: return Captured.NOTHING
        val store = item.store ?: return Captured.NOTHING
        val itemKey = item.key ?: return Captured.NOTHING
        // A loaded save or a new world superseded this entity (REN-70): it must not overwrite the loaded state
        if (!item.isRecording || store.generation != item.generation || spawned.go.isDead || spawned.go.parent !== go) return Captured.NOTHING
        val overrides = resolver.overridesOf(key.prefab, spawned.go)
        val moved = spawned.moved()
        if (!moved && overrides == spawned.overrides) return Captured.NOTHING
        if (!moved && !spawned.fromRecord && item.foreignChunk == null) {
            // Changed in place, never moved: placement still puts it there, so only the component state is recorded
            store.change(itemKey, item.originX, item.originZ, null, overrides, terrain.runtime.stateTime)
            return Captured.STATE
        }
        val layout = terrain.runtime.layout ?: return Captured.NOTHING
        val t = spawned.go.getComponent<Transform>() ?: return Captured.NOTHING
        val q = Quaternionf().rotationXYZ(
            Math.toRadians(t.rotation.x.toDouble()).toFloat(),
            Math.toRadians(t.rotation.y.toDouble()).toFloat(),
            Math.toRadians(t.rotation.z.toDouble()).toFloat(),
        )
        val transform = floatArrayOf(t.translation.x, t.translation.y, t.translation.z, q.x, q.y, q.z, q.w, t.scale.x, t.scale.y, t.scale.z)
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
                ?: Transform().also { entity.components.add(0, it); it.init(entity) }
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
     * Entities taken out of the terrain by someone else (gameplay, undo) are forgotten, not respawned. While the scene
     * runs, one moved elsewhere without [ScatterItem.detach] is recorded as taken; destroyed ones recorded themselves.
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

        /** Position, rotation (quaternion xyzw) and scale of a record (10 floats) onto [t]. */
        fun applyRecordedTransform(t: Transform, f: FloatArray) {
            t.translation.set(f[0], f[1], f[2])
            val euler = Quaternionf(f[3], f[4], f[5], f[6]).getEulerAnglesXYZ(Vector3f())
            t.rotation.set(euler.x.toDegreesF(), euler.y.toDegreesF(), euler.z.toDegreesF())
            t.scale.set(f[7], f[8], f[9])
        }
    }
}

/** Spawns per frame across all terrains (REN-28 §15.5 budget). */
const val DEFAULT_SCATTER_SPAWNS_PER_FRAME = 32

/**
 * Puts [entity] on [item]: terrain-local position, yaw, the item's uniform scale times [baseScale] (the prefab
 * root's own scale) and a tilt towards the ground normal by [alignToNormal].
 */
internal fun placeScatterEntity(entity: GameObject, item: ScatterInstance, alignToNormal: Float, baseScale: Vector3f) {
    val t = entity.getComponent<Transform>() ?: return
    t.translation.set(item.x, item.y, item.z)
    val tilt = Quaternionf().rotationTo(WORLD_UP, Vector3f(item.nx, item.ny, item.nz).normalize())
    val q = Quaternionf().slerp(tilt, alignToNormal.coerceIn(0f, 1f)).rotateY(item.yaw)
    val euler = q.getEulerAnglesXYZ(Vector3f())
    t.rotation.set(euler.x.toDegreesF(), euler.y.toDegreesF(), euler.z.toDegreesF())
    t.scale.set(baseScale).mul(item.scale)
}
