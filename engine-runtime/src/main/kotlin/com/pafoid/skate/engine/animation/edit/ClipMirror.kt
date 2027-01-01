package com.pafoid.skate.engine.animation.edit

import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.abs

/** [RigMirror] over the keys of a clip. */
object ClipMirror {
    fun apply(clip: SkClip, skeleton: Skeleton): SkClip {
        val rig = ClipRig(skeleton)
        val n = rig.boneCount
        val mirror = RigMirror(rig)
        val bindInverse = Array(n) { Matrix4f(rig.bindLocals[it]).invert() }
        val evaluator = ClipEvaluator(clip, rig)
        val cache = HashMap<Float, Array<Matrix4f>>()

        fun mirroredChannels(t: Float): Array<Matrix4f> = cache.getOrPut(t) {
            val out = Array(n) { Matrix4f() }
            mirror.apply(evaluator.locals(t), out)
            Array(n) { b -> Matrix4f(bindInverse[b]).mul(out[b]) }
        }

        val rigBones = rig.names.toSet()
        val out = ArrayList<SkTrack>()
        for (b in 0 until n) {
            if (mirror.unpaired[b]) { out += clip.tracks.filter { it.bone == rig.names[b] }; continue }
            val source = rig.names[mirror.twin[b]]
            val sourceTracks = clip.tracks.filter { it.bone == source }
            val rotationTimes = sourceTracks.firstOrNull { it.path == AnimationPath.ROTATION }?.keys?.map { it.time }.orEmpty()
            for (track in sourceTracks) {
                val keys = keyTimes(track, rotationTimes).map { k ->
                    val value = when (track.path) {
                        AnimationPath.ROTATION -> QuatMath.toRow(mirroredChannels(k.time)[b].getUnnormalizedRotation(Quaternionf()).normalize())
                        AnimationPath.TRANSLATION -> mirroredChannels(k.time)[b].getTranslation(Vector3f()).let { floatArrayOf(it.x, it.y, it.z) }
                        AnimationPath.SCALE -> k.value.toFloatArray()
                    }
                    SkKey(k.time, value.toList(), k.tangentMode.takeIf { !it.stored } ?: TangentMode.AUTO)
                }
                val rows = Array(keys.size) { keys[it].value.toFloatArray() }
                if (track.path == AnimationPath.ROTATION) QuatMath.makeContinuous(rows)
                val mirroredKeys = keys.mapIndexed { i, k -> k.copy(value = rows[i].toList()) }
                val constant = track.path == AnimationPath.TRANSLATION && track.keys.size == 1 &&
                    rows.all { r -> (0 until 3).all { abs(r[it] - rows[0][it]) <= CONSTANT_EPSILON } }
                val interpolation = if (track.keys.size < 2 && mirroredKeys.size > 1) InterpolationType.LINEAR else track.interpolation
                out += SkTrack(rig.names[b], track.path, interpolation, if (constant) mirroredKeys.take(1) else mirroredKeys)
            }
        }
        out += clip.tracks.filter { it.bone !in rigBones }
        return clip.copy(tracks = out)
    }

    /**
     * A translation also gets the source's rotation key times: when the rest pose is not exactly symmetric (a few
     * millimetres on real rigs) the mirrored offset turns with the twin's rotation.
     */
    private fun keyTimes(track: SkTrack, rotationTimes: List<Float>): List<SkKey> {
        if (track.path != AnimationPath.TRANSLATION || rotationTimes.isEmpty()) return track.keys
        val extra = rotationTimes.filter { t -> track.keys.none { abs(it.time - t) <= KeyEditing.TIME_EPSILON } }
        if (extra.isEmpty()) return track.keys
        val mode = if (track.interpolation == InterpolationType.CUBIC_SPLINE) TangentMode.AUTO else track.keys.first().tangentMode
        return (track.keys + extra.map { SkKey(it, track.keys.first().value, mode) }).sortedBy { it.time }
    }

    /** Rig units. */
    private const val CONSTANT_EPSILON = 1e-6f
}
