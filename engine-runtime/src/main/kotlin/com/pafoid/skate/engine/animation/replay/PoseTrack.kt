package com.pafoid.skate.engine.animation.replay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.replay.BYTES_PER_MEGABYTE
import com.pafoid.skate.engine.ecs.replay.DEFAULT_REPLAY_POSE_MEMORY_MB
import com.pafoid.skate.engine.ecs.replay.ReplayEntities
import com.pafoid.skate.engine.ecs.replay.ReplaySettings
import com.pafoid.skate.engine.ecs.replay.ReplayTrack
import com.pafoid.skate.engine.ecs.replay.defaultReplayTracks
import com.pafoid.skate.engine.ecs.replay.isReplayIgnored
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.SkeletonMath
import java.util.IdentityHashMap

/** Floats per bone: translation (3), rotation quaternion (4), scale (3). */
const val POSE_BONE_STRIDE = 10

/** Bytes of bookkeeping per character per frame: entity index, value offset and bone count. */
const val POSE_RECORD_HEADER_BYTES = 16

/** Bytes one character with [bones] bones costs per recorded frame. */
fun poseBytesPerCharacterFrame(bones: Int): Int = bones * POSE_BONE_STRIDE * Float.SIZE_BYTES + POSE_RECORD_HEADER_BYTES

/**
 * Records the final pose of every skinned character ([SkeletonComponent]) each recorded frame, and plays it back in
 * replay mode without running the Animator. The pose is read from the model-space bone transforms the skin palette is
 * built from, after animation, IK and ragdoll, and stored as local translation, rotation and scale per bone, so
 * playback shows exactly what was drawn and interpolates in local space. A garment whose skeleton a cloth writes is
 * left out: the cloth follows the replayed wearer.
 *
 * Storage is sized on the first recorded frame from the characters in the scene. It grows by a small block when
 * characters spawned since need more, and stops growing once every wanted frame fits, so recording does not allocate
 * per frame. It never holds more than [limitBytes] of poses, nor more than a quarter of the JVM's heap: a scene that
 * needs more overwrites its oldest frames, which stop being playable ([oldestFrame]).
 */
class PoseTrack(limitBytes: Long = DEFAULT_REPLAY_POSE_MEMORY_MB * BYTES_PER_MEGABYTE) : ReplayTrack {
    init {
        require(limitBytes > 0) { "the pose memory limit must be positive, was $limitBytes" }
    }

    /** The most bytes of poses this track holds. */
    val limitBytes: Long = minOf(limitBytes, Runtime.getRuntime().maxMemory() / HEAP_SHARE)

    override val name: String get() = "pose"

    private lateinit var entities: ReplayEntities
    private lateinit var ring: PoseRing
    private val sampler = PoseSampler()

    private var recordInB = IntArray(0)
    private val live = IdentityHashMap<SkeletonComponent, FloatArray>()
    private val blender = BoneBlender()

    override fun allocate(frames: Int, entities: ReplayEntities) {
        this.entities = entities
        ring = PoseRing(frames, limitBytes)
        recordInB = IntArray(entities.capacity) { -1 }
    }

    override val memoryBytes: Long get() = ring.memoryBytes + recordInB.size * 4L

    override fun capture(scene: Scene, frame: Long) {
        if (ring.validFrom == NO_FRAME) PoseNeed().apply { add(scene) }.reserveIn(ring)
        ring.begin(frame)
        captureChildren(scene)
    }

    private fun captureChildren(node: GameObject) {
        val children = node.children
        for (i in children.indices) {
            val go = children[i]
            if (go.isDead || go.isReplayIgnored) continue
            val skeleton = posedSkeleton(go)
            if (skeleton != null) captureCharacter(go, skeleton)
            captureChildren(go)
        }
    }

    private fun captureCharacter(go: GameObject, component: SkeletonComponent) {
        val bones = boneCount(component)
        if (bones == 0) return
        val record = ring.add(entities.indexOf(go), bones)
        if (record >= 0) sampler.sample(component.pose, bones, ring.values(record), ring.base(record))
    }

    override fun oldestFrame(frame: Long): Long = if (ring.validFrom == NO_FRAME) frame + 1 else ring.validFrom

    override fun apply(scene: Scene, a: Long, b: Long, alpha: Float) {
        if (!ring.isIntact(a) || !ring.isIntact(b)) return
        if (recordInB.size < entities.capacity) recordInB = IntArray(entities.capacity) { -1 }
        val t = alpha.coerceIn(0f, 1f)
        ring.forEachRecord(b) { r -> recordInB[ring.entity(r)] = r }
        ring.forEachRecord(a) { r ->
            val index = ring.entity(r)
            val other = recordInB[index]
            if (other >= 0) {
                applyRecord(index, r, other, t)
                recordInB[index] = HANDLED
            } else {
                applyRecord(index, r, r, 0f)
            }
        }
        ring.forEachRecord(b) { r ->
            val index = ring.entity(r)
            if (recordInB[index] >= 0) applyRecord(index, r, r, 0f)
            recordInB[index] = -1
        }
    }

    private fun applyRecord(index: Int, from: Int, to: Int, t: Float) {
        val component = entities.objectAt(index)?.let(::posedSkeleton) ?: return
        val pose = component.pose
        val bones = minOf(ring.bones(from), ring.bones(to), pose.localTransforms.size)
        blender.from = ring.values(from)
        blender.to = ring.values(to)
        val blended = blender.out
        val baseA = ring.base(from)
        val baseB = ring.base(to)
        for (i in 0 until bones) {
            val at = i * POSE_BONE_STRIDE
            blender.blend(baseA + at, baseB + at, t)
            pose.localTransforms[i].translationRotateScale(
                blended[0], blended[1], blended[2],
                blended[3], blended[4], blended[5], blended[6],
                blended[7], blended[8], blended[9],
            )
        }
        SkeletonMath.buildSkinMatrices(pose, component.matrixPalette)
        component.markPaletteDirty()
    }

    override fun enterReplay(scene: Scene) {
        live.clear()
        for (i in 0 until entities.count) {
            val component = entities.objectAt(i)?.let(::posedSkeleton) ?: continue
            val pose = component.pose
            val saved = FloatArray(pose.localTransforms.size * 16 + pose.globalTransforms.size * 16)
            for (b in pose.localTransforms.indices) pose.localTransforms[b].get(saved, b * 16)
            val globalsAt = pose.localTransforms.size * 16
            for (b in pose.globalTransforms.indices) pose.globalTransforms[b].get(saved, globalsAt + b * 16)
            live[component] = saved
        }
    }

    override fun exitReplay(scene: Scene) {
        for ((component, saved) in live) {
            val pose = component.pose
            for (b in pose.localTransforms.indices) pose.localTransforms[b].set(saved, b * 16)
            val globalsAt = pose.localTransforms.size * 16
            for (b in pose.globalTransforms.indices) pose.globalTransforms[b].set(saved, globalsAt + b * 16)
            SkeletonMath.buildSkinMatricesFromGlobal(pose, component.matrixPalette)
            component.markPaletteDirty()
        }
        live.clear()
    }

    override fun clear() {
        ring.clear()
    }
}

/** The ECS core's tracks plus a [PoseTrack], for [com.pafoid.skate.engine.ecs.replay.addReplay]. */
fun replayTracksWithPose(
    settings: ReplaySettings = ReplaySettings(),
    pose: PoseTrack = PoseTrack(settings.poseMemoryBytes),
): List<ReplayTrack> = defaultReplayTracks(settings) + pose

private fun posedSkeleton(go: GameObject): SkeletonComponent? =
    go.getComponent<SkeletonComponent>()?.takeIf { go.getComponent<ClothComponent>()?.driver == null }

private class PoseNeed {
    private var characters = 0
    private var frameFloats = 0
    private var largestFloats = 0

    fun add(node: GameObject) {
        val children = node.children
        for (i in children.indices) {
            val go = children[i]
            if (go.isDead || go.isReplayIgnored) continue
            val floats = (posedSkeleton(go)?.let(::boneCount) ?: 0) * POSE_BONE_STRIDE
            if (floats > 0) {
                characters++
                frameFloats += floats
                largestFloats = maxOf(largestFloats, floats)
            }
            add(go)
        }
    }

    fun reserveIn(ring: PoseRing) = ring.reserve(characters, frameFloats, largestFloats)
}

private fun boneCount(component: SkeletonComponent): Int {
    val pose = component.pose
    return minOf(pose.skeleton.boneCount, pose.globalTransforms.size, pose.localTransforms.size)
}

private const val HANDLED = -2
private const val HEAP_SHARE = 4
