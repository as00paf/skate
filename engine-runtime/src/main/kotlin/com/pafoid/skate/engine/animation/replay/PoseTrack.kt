package com.pafoid.skate.engine.animation.replay

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.replay.ReplayEntities
import com.pafoid.skate.engine.ecs.replay.ReplaySettings
import com.pafoid.skate.engine.ecs.replay.ReplayTrack
import com.pafoid.skate.engine.ecs.replay.defaultReplayTracks
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.SkeletonMath
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.math.sqrt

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
 * playback shows exactly what was drawn and interpolates in local space.
 *
 * Storage is one preallocated ring of floats sized for [characters] characters of [bonesPerCharacter] bones per frame
 * slot; recording never allocates. When a scene records more, the ring wraps sooner and the oldest frames stop being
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
    private var frames = 0

    private var values = FloatArray(0)
    private var recEntity = IntArray(0)
    private var recOffset = LongArray(0)
    private var recBones = IntArray(0)
    private var floatNext = 0L
    private var recNext = 0L

    private var frameOwner = LongArray(0)
    private var frameFirst = LongArray(0)
    private var frameCount = IntArray(0)
    private var frameFloatStart = 0L
    private var frameRecStart = 0L

    private var validFrom = NO_FRAME

    private var recordInB = IntArray(0)
    private val live = IdentityHashMap<SkeletonComponent, FloatArray>()

    private val nodeStack = ArrayList<Matrix4f>()
    private val inverse = Matrix4f()
    private val local = Matrix4f()
    private val translation = Vector3f()
    private val scale = Vector3f()
    private val rotation = Quaternionf()
    private val blended = FloatArray(POSE_BONE_STRIDE)

    override fun allocate(frames: Int, entities: ReplayEntities) {
        this.entities = entities
        this.frames = frames
        val records = frames * characters
        values = FloatArray(Math.multiplyExact(records, bonesPerCharacter * POSE_BONE_STRIDE))
        recEntity = IntArray(records)
        recOffset = LongArray(records)
        recBones = IntArray(records)
        frameOwner = LongArray(frames) { NO_FRAME }
        frameFirst = LongArray(frames)
        frameCount = IntArray(frames)
        recordInB = IntArray(entities.capacity) { -1 }
    }

    override val memoryBytes: Long
        get() = values.size * 4L + recEntity.size * (4L + 8L + 4L) + frameOwner.size * (8L + 8L + 4L) +
            recordInB.size * 4L

    override fun capture(scene: Scene, frame: Long) {
        val slot = slot(frame)
        frameOwner[slot] = frame
        frameFirst[slot] = recNext
        frameFloatStart = floatNext
        frameRecStart = recNext
        captureChildren(scene)
        frameCount[slot] = (recNext - frameRecStart).toInt()
        if (validFrom == NO_FRAME) validFrom = frame
        while (validFrom <= frame && !isIntact(validFrom)) validFrom++
    }

    private fun captureChildren(node: GameObject) {
        val children = node.children
        for (i in children.indices) {
            val go = children[i]
            if (go.isDead) continue
            val skeleton = go.getComponent<SkeletonComponent>()
            if (skeleton != null) captureCharacter(go, skeleton)
            captureChildren(go)
        }
    }

    private fun captureCharacter(go: GameObject, component: SkeletonComponent) {
        val pose = component.pose
        val bones = minOf(pose.skeleton.boneCount, pose.globalTransforms.size, pose.localTransforms.size)
        val size = bones * POSE_BONE_STRIDE
        if (bones == 0 || recNext - frameRecStart >= recEntity.size) return
        var at = floatNext
        val physical = (at % values.size).toInt()
        if (physical + size > values.size) at += values.size - physical
        if (at + size - frameFloatStart > values.size) return
        val base = (at % values.size).toInt()
        val skeleton = pose.skeleton
        for (i in 0 until bones) if (skeleton.bones[i] == null) writeIdentity(base + i * POSE_BONE_STRIDE)
        captureBone(skeleton.rootBone, null, 0, pose.globalTransforms, bones, base)
        val r = (recNext % recEntity.size).toInt()
        recEntity[r] = entities.indexOf(go)
        recOffset[r] = at
        recBones[r] = bones
        recNext++
        floatNext = at + size
    }

    /** Local = inverse(parent global) x global; nodes without a bone slot keep their own local transform. */
    private fun captureBone(bone: Bone, parent: Matrix4f?, depth: Int, globals: Array<Matrix4f>, bones: Int, base: Int) {
        val global: Matrix4f
        if (bone.index in 0 until bones) {
            global = globals[bone.index]
            if (parent == null) local.set(global) else inverse.set(parent).invert().mul(global, local)
            writeTrs(local, base + bone.index * POSE_BONE_STRIDE)
        } else {
            global = node(depth)
            if (parent == null) global.set(bone.localTransform) else parent.mul(bone.localTransform, global)
        }
        val children = bone.children
        for (i in children.indices) captureBone(children[i], global, depth + 1, globals, bones, base)
    }

    private fun node(depth: Int): Matrix4f {
        while (nodeStack.size <= depth) nodeStack.add(Matrix4f())
        return nodeStack[depth]
    }

    private fun writeTrs(m: Matrix4f, at: Int) {
        m.getTranslation(translation)
        m.getScale(scale)
        m.getNormalizedRotation(rotation)
        values[at] = translation.x
        values[at + 1] = translation.y
        values[at + 2] = translation.z
        values[at + 3] = rotation.x
        values[at + 4] = rotation.y
        values[at + 5] = rotation.z
        values[at + 6] = rotation.w
        values[at + 7] = scale.x
        values[at + 8] = scale.y
        values[at + 9] = scale.z
    }

    private fun writeIdentity(at: Int) {
        values.fill(0f, at, at + POSE_BONE_STRIDE)
        values[at + 6] = 1f
        values[at + 7] = 1f
        values[at + 8] = 1f
        values[at + 9] = 1f
    }

    private fun isIntact(frame: Long): Boolean {
        val slot = slot(frame)
        if (frameOwner[slot] != frame) return false
        if (frameCount[slot] == 0) return true
        val first = frameFirst[slot]
        return first >= recNext - recEntity.size && recOffset[(first % recEntity.size).toInt()] >= floatNext - values.size
    }

    override fun oldestFrame(frame: Long): Long = if (validFrom == NO_FRAME) frame + 1 else validFrom

    override fun apply(scene: Scene, a: Long, b: Long, alpha: Float) {
        if (validFrom == NO_FRAME || a < validFrom || !isIntact(a) || !isIntact(b)) return
        if (recordInB.size < entities.capacity) recordInB = IntArray(entities.capacity) { -1 }
        val t = alpha.coerceIn(0f, 1f)
        val slotA = slot(a)
        val slotB = slot(b)
        forEachRecord(slotB) { r -> recordInB[recEntity[r]] = r }
        forEachRecord(slotA) { r ->
            val index = recEntity[r]
            val other = recordInB[index]
            if (other >= 0) {
                applyRecord(index, r, other, t)
                recordInB[index] = HANDLED
            } else {
                applyRecord(index, r, r, 0f)
            }
        }
        forEachRecord(slotB) { r ->
            val index = recEntity[r]
            if (recordInB[index] >= 0) applyRecord(index, r, r, 0f)
            recordInB[index] = -1
        }
    }

    private inline fun forEachRecord(slot: Int, action: (Int) -> Unit) {
        val first = frameFirst[slot]
        for (k in 0 until frameCount[slot]) action(((first + k) % recEntity.size).toInt())
    }

    private fun applyRecord(index: Int, from: Int, to: Int, t: Float) {
        val component = entities.objectAt(index)?.getComponent<SkeletonComponent>() ?: return
        val pose = component.pose
        val bones = minOf(recBones[from], recBones[to], pose.localTransforms.size)
        val baseA = (recOffset[from] % values.size).toInt()
        val baseB = (recOffset[to] % values.size).toInt()
        for (i in 0 until bones) {
            blendBone(values, baseA + i * POSE_BONE_STRIDE, baseB + i * POSE_BONE_STRIDE, t, blended)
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
            val component = entities.objectAt(i)?.getComponent<SkeletonComponent>() ?: continue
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
        floatNext = 0
        recNext = 0
        frameOwner.fill(NO_FRAME)
        validFrom = NO_FRAME
    }

    private fun slot(frame: Long): Int = (frame % frames).toInt()
}

/** The ECS core's tracks plus a [PoseTrack], for [com.pafoid.skate.engine.ecs.replay.addReplay]. */
fun replayTracksWithPose(settings: ReplaySettings = ReplaySettings(), pose: PoseTrack = PoseTrack()): List<ReplayTrack> =
    defaultReplayTracks(settings) + pose

/**
 * Writes into [out] the bone between [a] and [b] (offsets in [values]) at [t]: linear translation and scale,
 * normalized-lerp rotation along the shorter arc.
 */
internal fun blendBone(values: FloatArray, a: Int, b: Int, t: Float, out: FloatArray) {
    for (k in 0 until 3) out[k] = lerp(values[a + k], values[b + k], t)
    for (k in 7 until POSE_BONE_STRIDE) out[k] = lerp(values[a + k], values[b + k], t)
    var dot = 0f
    for (k in 3 until 7) dot += values[a + k] * values[b + k]
    val sign = if (dot < 0f) -1f else 1f
    var length = 0f
    for (k in 3 until 7) {
        val v = lerp(values[a + k], values[b + k] * sign, t)
        out[k] = v
        length += v * v
    }
    val inv = if (length > 0f) 1f / sqrt(length) else 1f
    for (k in 3 until 7) out[k] *= inv
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private const val NO_FRAME = Long.MIN_VALUE
private const val HANDLED = -2
