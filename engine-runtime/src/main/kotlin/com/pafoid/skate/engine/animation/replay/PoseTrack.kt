package com.pafoid.skate.engine.animation.replay

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.replay.ReplayEntities
import com.pafoid.skate.engine.ecs.replay.ReplaySettings
import com.pafoid.skate.engine.ecs.replay.ReplayTrack
import com.pafoid.skate.engine.ecs.replay.defaultReplayTracks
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
 * Storage is one preallocated ring sized for [characters] characters of [bonesPerCharacter] bones per frame slot;
 * recording never allocates. When a scene records more, the ring wraps sooner and the oldest frames stop being
 * playable ([oldestFrame]).
 */
class PoseTrack(
    private val characters: Int = 4,
    private val bonesPerCharacter: Int = 80,
) : ReplayTrack {
    init {
        require(characters > 0 && bonesPerCharacter > 0) { "pose track sizes must be positive" }
    }

    override val name: String get() = "pose"

    private lateinit var entities: ReplayEntities
    private lateinit var ring: PoseRing
    private val sampler = PoseSampler()
    private var validFrom = NO_FRAME

    private var recordInB = IntArray(0)
    private val live = IdentityHashMap<SkeletonComponent, FloatArray>()
    private val blended = FloatArray(POSE_BONE_STRIDE)

    override fun allocate(frames: Int, entities: ReplayEntities) {
        this.entities = entities
        ring = PoseRing(frames, characters, bonesPerCharacter)
        recordInB = IntArray(entities.capacity) { -1 }
    }

    override val memoryBytes: Long get() = ring.memoryBytes + recordInB.size * 4L

    override fun capture(scene: Scene, frame: Long) {
        ring.begin(frame)
        captureChildren(scene)
        ring.end(frame)
        if (validFrom == NO_FRAME) validFrom = frame
        while (validFrom <= frame && !ring.isIntact(validFrom)) validFrom++
    }

    private fun captureChildren(node: GameObject) {
        val children = node.children
        for (i in children.indices) {
            val go = children[i]
            if (go.isDead) continue
            val skeleton = posedSkeleton(go)
            if (skeleton != null) captureCharacter(go, skeleton)
            captureChildren(go)
        }
    }

    private fun captureCharacter(go: GameObject, component: SkeletonComponent) {
        val pose = component.pose
        val bones = minOf(pose.skeleton.boneCount, pose.globalTransforms.size, pose.localTransforms.size)
        if (bones == 0) return
        val at = ring.add(entities.indexOf(go), bones)
        if (at >= 0) sampler.sample(pose, bones, ring.values, at)
    }

    override fun oldestFrame(frame: Long): Long = if (validFrom == NO_FRAME) frame + 1 else validFrom

    override fun apply(scene: Scene, a: Long, b: Long, alpha: Float) {
        val playable = validFrom != NO_FRAME && a >= validFrom
        if (!playable || !ring.isIntact(a) || !ring.isIntact(b)) return
        if (recordInB.size < entities.capacity) recordInB = IntArray(entities.capacity) { -1 }
        val t = alpha.coerceIn(0f, 1f)
        ring.forEachRecord(b) { r -> recordInB[ring.entity[r]] = r }
        ring.forEachRecord(a) { r ->
            val index = ring.entity[r]
            val other = recordInB[index]
            if (other >= 0) {
                applyRecord(index, r, other, t)
                recordInB[index] = HANDLED
            } else {
                applyRecord(index, r, r, 0f)
            }
        }
        ring.forEachRecord(b) { r ->
            val index = ring.entity[r]
            if (recordInB[index] >= 0) applyRecord(index, r, r, 0f)
            recordInB[index] = -1
        }
    }

    private fun applyRecord(index: Int, from: Int, to: Int, t: Float) {
        val component = entities.objectAt(index)?.let(::posedSkeleton) ?: return
        val pose = component.pose
        val bones = minOf(ring.bones[from], ring.bones[to], pose.localTransforms.size)
        val baseA = ring.base(from)
        val baseB = ring.base(to)
        for (i in 0 until bones) {
            blendBone(ring.values, baseA + i * POSE_BONE_STRIDE, baseB + i * POSE_BONE_STRIDE, t, blended)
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
        validFrom = NO_FRAME
    }
}

/** The ECS core's tracks plus a [PoseTrack], for [com.pafoid.skate.engine.ecs.replay.addReplay]. */
fun replayTracksWithPose(
    settings: ReplaySettings = ReplaySettings(),
    pose: PoseTrack = PoseTrack(),
): List<ReplayTrack> = defaultReplayTracks(settings) + pose

private fun posedSkeleton(go: GameObject): SkeletonComponent? =
    go.getComponent<SkeletonComponent>()?.takeIf { go.getComponent<ClothComponent>()?.driver == null }

private const val HANDLED = -2
