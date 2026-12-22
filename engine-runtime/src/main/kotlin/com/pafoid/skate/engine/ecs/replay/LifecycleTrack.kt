package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene

/**
 * Creates a stand-in for an entity that existed at a replayed time but is gone from the live scene (debris, a
 * projectile, a destroyed piece). Return null to leave it out. The stand-in is added to the scene as runtime-only
 * for the length of replay mode, and the other tracks write to it in place of the entity.
 */
fun interface ReplaySpawner {
    fun spawn(scene: Scene, guid: String, name: String): GameObject?
}

/**
 * Records when entities appear in and disappear from the scene (spawned debris, projectiles, destroyed objects),
 * keyed by GUID, as events in a preallocated ring of [capacity] events. Entities present at the first recorded frame
 * are not events. In replay, an entity is shown only while it was alive at the replayed time: one that exists live
 * but was not yet spawned is hidden ([GameObject.isVisible]), and one alive then but gone now gets a stand-in from
 * [spawner] if there is one. Leaving replay restores visibility and removes the stand-ins.
 */
class LifecycleTrack(
    private val capacity: Int = 16384,
    var spawner: ReplaySpawner? = null,
) : ReplayTrack {
    override val name: String get() = "lifecycle"

    private lateinit var entities: ReplayEntities
    private val events = LifecycleEvents(capacity)

    private var known = BooleanArray(0)
    private var alive = BooleanArray(0)
    private var seenStamp = IntArray(0)
    private var stamp = 0
    private var recording = false

    private var state = ByteArray(0)
    private var liveVisible = BooleanArray(0)
    private var liveObject = arrayOfNulls<GameObject>(0)
    private var standIn = arrayOfNulls<GameObject>(0)
    private var inReplay = false

    /** Entities alive at the replayed time that are gone live and got no stand-in, at the last [apply]. */
    var missingEntities = 0
        private set

    override val memoryBytes: Long
        get() = events.memoryBytes + known.size * 2L + seenStamp.size * 4L + state.size +
            liveVisible.size + (liveObject.size + standIn.size) * 8L

    override fun allocate(frames: Int, entities: ReplayEntities) {
        this.entities = entities
        ensureEntityCapacity(entities.capacity)
    }

    override fun capture(scene: Scene, frame: Long) {
        stamp++
        visit(scene, frame)
        for (i in 0 until entities.count) {
            if (alive[i] && seenStamp[i] != stamp) {
                alive[i] = false
                events.add(frame, i, isSpawn = false)
            }
        }
        recording = true
    }

    private fun visit(node: GameObject, frame: Long) {
        val children = node.children
        for (c in children.indices) {
            val go = children[c]
            if (go.isDead || go.isReplayIgnored) continue
            val i = entities.indexOf(go)
            if (i >= known.size) ensureEntityCapacity(entities.capacity)
            seenStamp[i] = stamp
            if (!alive[i]) {
                if (recording || known[i]) events.add(frame, i, isSpawn = true)
                alive[i] = true
                known[i] = true
            }
            visit(go, frame)
        }
    }

    override fun oldestFrame(frame: Long): Long = events.validFrom

    /** Whether entity [index] was alive at [frame], from the recorded events. */
    fun isAliveAt(index: Int, frame: Long): Boolean {
        ensureEntityCapacity(entities.capacity)
        events.resolve(frame, state, entities.count)
        return index < entities.count && isAliveState(state[index])
    }

    override fun apply(scene: Scene, a: Long, b: Long, alpha: Float) {
        ensureEntityCapacity(entities.capacity)
        events.resolve(if (alpha >= 1f) b else a, state, entities.count)
        var missing = 0
        for (i in 0 until entities.count) {
            val shown = isAliveState(state[i])
            val live = liveObject[i]
            if (live != null && live.parent != null) {
                live.isVisible = shown && liveVisible[i]
                continue
            }
            if (shown && standIn[i] == null) {
                val spawned = spawnStandIn(spawner, scene, entities.guidAt(i), live?.name)
                spawned?.let { entities.setObject(i, it) }
                standIn[i] = spawned
            }
            val stand = standIn[i]
            stand?.isVisible = shown
            if (shown && stand == null) missing++
        }
        missingEntities = missing
    }

    override fun enterReplay(scene: Scene) {
        ensureEntityCapacity(entities.capacity)
        for (i in 0 until entities.count) {
            val go = entities.objectAt(i)
            liveObject[i] = go
            liveVisible[i] = go?.isVisible ?: true
            standIn[i] = null
        }
        inReplay = true
    }

    override fun exitReplay(scene: Scene) {
        if (!inReplay) return
        for (i in 0 until entities.count) {
            val live = liveObject[i]
            if (live != null) live.isVisible = liveVisible[i]
            standIn[i]?.let { (it.parent ?: scene).removeChild(it) }
            standIn[i] = null
            entities.setObject(i, live)
            liveObject[i] = null
        }
        missingEntities = 0
        inReplay = false
    }

    override fun clear() {
        events.clear()
        known.fill(false)
        alive.fill(false)
        seenStamp.fill(0)
        stamp = 0
        recording = false
    }

    private fun ensureEntityCapacity(size: Int) {
        if (known.size >= size) return
        known = known.copyOf(size)
        alive = alive.copyOf(size)
        seenStamp = seenStamp.copyOf(size)
        state = state.copyOf(size)
        liveVisible = liveVisible.copyOf(size)
        liveObject = liveObject.copyOf(size)
        standIn = standIn.copyOf(size)
    }
}

private fun spawnStandIn(spawner: ReplaySpawner?, scene: Scene, guid: String, name: String?): GameObject? {
    val go = spawner?.spawn(scene, guid, name ?: guid) ?: return null
    go.isRuntimeOnly = true
    scene.addChild(go)
    return go
}
