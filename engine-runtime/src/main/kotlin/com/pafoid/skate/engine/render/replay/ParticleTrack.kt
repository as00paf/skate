package com.pafoid.skate.engine.render.replay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayBuffer
import com.pafoid.skate.engine.ecs.replay.ReplayEntities
import com.pafoid.skate.engine.ecs.replay.ReplayTrack
import com.pafoid.skate.engine.ecs.replay.isReplayIgnored
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.particles.ParticleSimulator
import org.joml.Matrix4f

/**
 * Records what every [ParticleEmitter] spawned: when, how many, from which seed, with which settings and where the
 * emitter stood. Particles themselves are not stored. [apply] launches the ones alive at the replayed time again, each
 * from its own seed, and moves them there directly, so a replay can seek, scrub and run backwards.
 *
 * The replayed particles are drawn in place of the live ones, which stay frozen in their emitters until the replay
 * ends. An emitter that is gone since (a pooled dust burst) replays too, and one that was hidden shows no particles.
 *
 * Storage is one ring for [spawnsPerFrame] spawning emitters per recorded frame on average; when a scene records
 * more, the oldest frames stop being playable ([oldestFrame]).
 */
@Suppress("TooManyFunctions")
class ParticleTrack(private val spawnsPerFrame: Int = 8) : ReplayTrack {
    init {
        require(spawnsPerFrame > 0) { "spawnsPerFrame must be positive" }
    }

    override val name: String get() = "particles"

    private lateinit var entities: ReplayEntities
    private lateinit var records: ParticleRecords
    private val look = EmitterLook()
    private var frames = 0
    private var newestFrame = -1L
    private var validFrom = 0L
    private var longestLife = 0f

    private var knownRun = IntArray(0)
    private var knownSpawned = IntArray(0)
    private var seenAt = LongArray(0)
    private var showing = BooleanArray(0)

    private var replaying = false
    private val shown = ArrayList<ParticleEmitter>()
    private val stage = ArrayList<ParticleEmitter>()
    private var staged = 0
    private var shownRun = IntArray(0)
    private var shownBy = arrayOfNulls<ParticleEmitter>(0)
    private var visited = BooleanArray(0)
    private val launcher = ParticleEmitter()
    private val world = Matrix4f()

    /** Emitters holding the particles alive at the last applied time. */
    val emitters: List<ParticleEmitter> get() = shown

    override val memoryBytes: Long
        get() = records.memoryBytes + knownRun.size * (4L + 4L + 8L + 1L) + shownRun.size * (4L + 8L + 1L)

    override fun allocate(frames: Int, entities: ReplayEntities) {
        this.frames = frames
        this.entities = entities
        records = ParticleRecords(frames, frames * spawnsPerFrame)
        fitEntities()
    }

    override fun capture(scene: Scene, frame: Long) {
        records.begin(frame)
        visit(scene, frame)
        for (i in 0 until entities.count) {
            if (i < showing.size && showing[i] && seenAt[i] != frame) hide(i, frame)
        }
        newestFrame = frame
        validFrom = maxOf(validFrom, frame - frames + 1)
        while (validFrom <= frame && !records.isIntact(validFrom)) validFrom++
    }

    private fun visit(node: GameObject, frame: Long) {
        val children = node.children
        for (c in children.indices) {
            val go = children[c]
            if (go.isDead || go.isReplayIgnored) continue
            val emitter = go.getComponent<ParticleEmitter>()
            if (emitter != null && (emitter.runtime.spawned > 0 || entities.find(go.guid) >= 0)) {
                record(go, emitter, frame)
            }
            visit(go, frame)
        }
    }

    private fun record(go: GameObject, emitter: ParticleEmitter, frame: Long) {
        val index = entities.indexOf(go)
        fitEntities()
        val runtime = emitter.runtime
        val sameRun = knownRun[index] == runtime.run
        val first = when {
            newestFrame < 0 -> runtime.spawned - runtime.pool.count
            sameRun -> knownSpawned[index]
            else -> 0
        }
        knownRun[index] = runtime.run
        knownSpawned[index] = runtime.spawned
        if (!go.isVisible || !go.isEnabled || !emitter.enabled) return
        seenAt[index] = frame
        val born = runtime.spawned - first
        val transform = go.getComponent<Transform>()
        if (born > 0 && transform != null) {
            val r = records.add(frame)
            if (r < 0) return
            records.entity[r] = index
            records.run[r] = runtime.run
            records.seed[r] = runtime.seed
            records.first[r] = first
            records.count[r] = born
            records.setTiming(r, runtime.sinceSpawn, runtime.lastStep)
            records.setWorld(r, transform.worldMatrix)
            look.write(emitter, records.looks, records.lookAt(r))
            longestLife = maxOf(longestLife, emitter.lifetimeMin, emitter.lifetimeMax)
            showing[index] = true
        } else if (!sameRun && showing[index]) {
            hide(index, frame)
        }
    }

    private fun hide(index: Int, frame: Long) {
        showing[index] = false
        val r = records.add(frame)
        if (r < 0) return
        records.entity[r] = index
        records.run[r] = NO_RUN
        records.count[r] = 0
        records.setTiming(r, 0f, 0f)
    }

    override fun oldestFrame(frame: Long): Long = validFrom

    override fun enterReplay(scene: Scene) {
        replaying = true
    }

    override fun exitReplay(scene: Scene) {
        replaying = false
        shown.clear()
        stage.forEach { it.runtime.pool.clear() }
    }

    override fun apply(scene: Scene, a: Long, b: Long, alpha: Float) {
        shown.clear()
        staged = 0
        val buffer = scene.replay?.buffer ?: return
        if (shownRun.size < entities.capacity) {
            shownRun = IntArray(entities.capacity)
            shownBy = arrayOfNulls(entities.capacity)
            visited = BooleanArray(entities.capacity)
        }
        visited.fill(false)
        shownBy.fill(null)
        val from = buffer.timeOf(a)
        showAt(buffer, b, from + (buffer.timeOf(b) - from) * alpha.coerceIn(0f, 1f))
    }

    /** From the newest records back: an emitter's first record found tells its run and its look at [time]. */
    private fun showAt(buffer: ReplayBuffer, newest: Long, time: Double) {
        val oldest = maxOf(newestFrame - frames + 1, 0L)
        var frame = newest
        while (frame >= oldest && records.isIntact(frame) && buffer.timeOf(frame) > time - longestLife) {
            val at = buffer.timeOf(frame)
            records.forEachNewestFirst(frame) { r ->
                val age = time - (at - records.sinceSpawn(r))
                if (age >= 0.0) show(r, age.toFloat())
            }
            frame--
        }
    }

    private fun show(r: Int, age: Float) {
        val index = records.entity[r]
        val run = records.run[r]
        if (!visited[index]) {
            visited[index] = true
            shownRun[index] = run
            if (run != NO_RUN) shownBy[index] = putOnStage(r)
        } else if (shownRun[index] != run) {
            shownRun[index] = NO_RUN
        }
        val emitter = shownBy[index]
        if (emitter == null || run == NO_RUN || shownRun[index] != run) return
        look.read(records.looks, records.lookAt(r), launcher)
        val from = records.world(r, world)
        val pool = emitter.runtime.pool
        for (n in 0 until records.count[r]) {
            if (pool.count == pool.capacity) pool.ensureCapacity(pool.capacity * 2 + 1)
            val i = ParticleSimulator.launch(launcher, pool, records.seed[r], records.first[r] + n, from)
            ParticleSimulator.advance(launcher, pool, i, age, records.step(r))
        }
    }

    private fun putOnStage(r: Int): ParticleEmitter {
        if (staged == stage.size) stage += ParticleEmitter()
        val emitter = stage[staged++]
        look.read(records.looks, records.lookAt(r), emitter)
        emitter.runtime.pool.clear()
        shown += emitter
        return emitter
    }

    override fun clear() {
        records.clear()
        newestFrame = -1L
        validFrom = 0L
        longestLife = 0f
        knownRun.fill(NO_RUN)
        knownSpawned.fill(0)
        seenAt.fill(-1L)
        showing.fill(false)
        shown.clear()
    }

    private fun fitEntities() {
        val size = entities.capacity
        val known = knownRun.size
        if (known >= size) return
        knownRun = knownRun.copyOf(size).also { it.fill(NO_RUN, known, size) }
        knownSpawned = knownSpawned.copyOf(size)
        seenAt = seenAt.copyOf(size).also { it.fill(-1L, known, size) }
        showing = showing.copyOf(size)
    }

    companion object {
        /** The particles to draw while [scene] plays a replay with a particle track; null to draw the live ones. */
        internal fun replayed(scene: Scene): List<ParticleEmitter>? {
            val tracks = scene.replay?.buffer?.tracks ?: return null
            val track = tracks.firstOrNull { it is ParticleTrack && it.replaying } as ParticleTrack?
            return track?.shown
        }
    }
}
