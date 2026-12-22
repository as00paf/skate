package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Records the local translation, rotation and scale of every entity with a [Transform], keyed by GUID. A frame holds
 * only the entities whose pose changed since the previous frame, so static entities cost nothing between keyframes,
 * and the children of a moving parent cost nothing at all (their local pose does not change). Every
 * [ReplaySettings.keyframeInterval] frames a keyframe holds every entity, so playback can start anywhere: it rolls
 * forward from the keyframe before the wanted frame.
 *
 * Records live in one preallocated ring ([ReplaySettings.transformRecords]); when it wraps, the frames whose records
 * were overwritten stop being playable ([oldestFrame]).
 */
class TransformTrack(private val settings: ReplaySettings = ReplaySettings()) : ReplayTrack {
    override val name: String get() = "transform"

    private val keyInterval = settings.keyframeInterval
    private lateinit var entities: ReplayEntities
    private lateinit var records: PoseRecords

    private var lastPose = FloatArray(0)
    private var hasLast = BooleanArray(0)
    private var moved = BooleanArray(0)

    private var lastKeyFrame = NO_FRAME
    private var validFrom = NO_FRAME
    private var keyThisFrame = false

    private val cursorA = Cursor()
    private val cursorB = Cursor()

    private var liveTrs = FloatArray(0)
    private var liveEuler = FloatArray(0)
    private var liveSaved = BooleanArray(0)

    private val scratch = FloatArray(POSE_STRIDE)
    private val eulerHint = Vector3f()
    private val rotation = Quaternionf()

    internal val recordsWritten: Long get() = records.written

    override fun allocate(frames: Int, entities: ReplayEntities) {
        this.entities = entities
        records = PoseRecords(frames, settings.transformRecords)
        ensureEntityCapacity(entities.capacity)
    }

    override val memoryBytes: Long
        get() = records.memoryBytes + lastPose.size * 4L + hasLast.size + moved.size + cursorA.bytes + cursorB.bytes +
            liveTrs.size * 4L + liveEuler.size * 4L + liveSaved.size

    override fun capture(scene: Scene, frame: Long) {
        keyThisFrame = lastKeyFrame == NO_FRAME || frame - lastKeyFrame >= keyInterval || lastKeyFrame < validFrom
        records.begin(frame, keyThisFrame)
        captureChildren(scene)
        records.end(frame)
        if (keyThisFrame) {
            lastKeyFrame = frame
            if (validFrom == NO_FRAME) validFrom = frame
        }
        if (validFrom != NO_FRAME) validFrom = records.firstIntactKey(validFrom, frame)
    }

    private fun captureChildren(node: GameObject) {
        val children = node.children
        for (i in children.indices) {
            val go = children[i]
            if (go.isDead || go.isReplayIgnored) continue
            val transform = go.getComponent<Transform>()
            if (transform != null) captureEntity(go, transform)
            captureChildren(go)
        }
    }

    private fun captureEntity(go: GameObject, transform: Transform) {
        val index = entities.indexOf(go)
        if (index >= hasLast.size) ensureEntityCapacity(entities.capacity)
        readPose(transform, scratch)
        val base = index * POSE_STRIDE
        val known = hasLast[index]
        val changed = !known || !samePose(lastPose, base, scratch)
        if (known && changed) moved[index] = true
        if ((changed || keyThisFrame) && records.add(index, scratch)) {
            scratch.copyInto(lastPose, base)
            hasLast[index] = true
        }
    }

    override fun oldestFrame(frame: Long): Long = if (validFrom == NO_FRAME) frame + 1 else validFrom

    override fun apply(scene: Scene, a: Long, b: Long, alpha: Float) {
        if (validFrom == NO_FRAME || a < validFrom) return
        cursorA.seek(a)
        cursorB.seek(b)
        val t = alpha.coerceIn(0f, 1f)
        for (i in 0 until entities.count) {
            val transform = if (moved[i]) entities.objectAt(i)?.getComponent<Transform>() else null
            val hasA = cursorA.has[i]
            val hasB = cursorB.has[i]
            if (transform == null || !(hasA || hasB)) continue
            val from = if (hasA) cursorA.pose else cursorB.pose
            val to = if (hasB) cursorB.pose else cursorA.pose
            blendPose(from, to, i * POSE_STRIDE, t, scratch)
            writePose(transform, scratch, rotation)
        }
    }

    override fun enterReplay(scene: Scene) {
        ensureEntityCapacity(entities.capacity)
        for (i in 0 until entities.count) {
            val transform = entities.objectAt(i)?.getComponent<Transform>()
            liveSaved[i] = transform != null
            if (transform != null) {
                readPose(transform, scratch)
                scratch.copyInto(liveTrs, i * POSE_STRIDE)
                val euler = transform.rotation
                liveEuler[i * 3] = euler.x
                liveEuler[i * 3 + 1] = euler.y
                liveEuler[i * 3 + 2] = euler.z
            }
        }
        cursorA.reset()
        cursorB.reset()
    }

    override fun exitReplay(scene: Scene) {
        for (i in 0 until entities.count) {
            val transform = if (liveSaved[i]) entities.objectAt(i)?.getComponent<Transform>() else null
            liveSaved[i] = false
            if (transform != null) {
                val base = i * POSE_STRIDE
                transform.translation.set(liveTrs[base], liveTrs[base + 1], liveTrs[base + 2])
                rotation.set(liveTrs[base + 3], liveTrs[base + 4], liveTrs[base + 5], liveTrs[base + 6])
                eulerHint.set(liveEuler[i * 3], liveEuler[i * 3 + 1], liveEuler[i * 3 + 2])
                transform.setOrientation(rotation, eulerHint)
                transform.scale.set(liveTrs[base + 7], liveTrs[base + 8], liveTrs[base + 9])
            }
        }
    }

    override fun clear() {
        records.clear()
        hasLast.fill(false)
        moved.fill(false)
        lastKeyFrame = NO_FRAME
        validFrom = NO_FRAME
        cursorA.reset()
        cursorB.reset()
    }

    private fun ensureEntityCapacity(capacity: Int) {
        if (hasLast.size >= capacity) return
        lastPose = lastPose.copyOf(capacity * POSE_STRIDE)
        hasLast = hasLast.copyOf(capacity)
        moved = moved.copyOf(capacity)
        liveTrs = liveTrs.copyOf(capacity * POSE_STRIDE)
        liveEuler = liveEuler.copyOf(capacity * 3)
        liveSaved = liveSaved.copyOf(capacity)
        cursorA.grow(capacity)
        cursorB.grow(capacity)
    }

    /** The pose of every entity at one frame: rolls forward frame by frame, or restarts from a keyframe. */
    private inner class Cursor {
        var frame = NO_FRAME
        var pose = FloatArray(0)
        var has = BooleanArray(0)

        val bytes: Long get() = pose.size * 4L + has.size

        fun grow(capacity: Int) {
            pose = pose.copyOf(capacity * POSE_STRIDE)
            has = has.copyOf(capacity)
        }

        fun reset() {
            frame = NO_FRAME
        }

        fun seek(target: Long) {
            if (has.size < entities.capacity) grow(entities.capacity)
            if (canRollTo(target)) {
                for (f in frame + 1..target) records.rollInto(f, pose, has)
            } else {
                var key = target
                while (key > validFrom && !records.isKey(key)) key--
                has.fill(false)
                for (f in key..target) records.rollInto(f, pose, has)
            }
            frame = target
        }

        private fun canRollTo(target: Long): Boolean =
            frame != NO_FRAME && frame >= validFrom && frame <= target && target - frame <= keyInterval
    }
}
