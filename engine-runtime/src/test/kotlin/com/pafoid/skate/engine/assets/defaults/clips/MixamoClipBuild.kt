package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.edit.ClipEditing
import com.pafoid.skate.engine.animation.edit.Reduction
import com.pafoid.skate.engine.animation.edit.RootMotionBake
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkIkCurve
import com.pafoid.skate.engine.animation.edit.SkKey
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.io.File
import java.util.Locale
import kotlin.math.ceil

/**
 * The generator of [MixamoParkourClips] and [MixamoSwimClips]: the engine ships the clips it built. Writes
 * `summary.txt` (each source's length and root path) next to the FBX files, for placing windows and curves.
 */
object MixamoClipBuild {
    fun build(source: File, specs: List<MixamoParkourClips.Spec>): List<String> {
        val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
            .loadModel("assets/Models/james.glb").skeleton.orFail()
        val rewritten = ArrayList<String>()
        val summary = StringBuilder()
        for (spec in specs) {
            val fbx = File(source, spec.source).takeIf { it.isFile }
                ?: File(EngineDefaults.REPO_ASSETS_DIR, "Animations/${spec.source}")
            check(fbx.isFile) { "missing download: ${fbx.path}" }
            val clip = AnimationLoader().loadAnimations(fbx.path).single()
            summary.append(describe(spec, clip))
            val authored = author(spec, clip, james)
            if (spec.fromApex) checkStartsAtTheApex(spec, clip, authored, james)
            val path = EngineDefaults.logicalPath(MixamoParkourClips.reference(spec)).orFail()
            val file = File(EngineDefaults.REPO_ASSETS_DIR, path)
            val current = file.takeIf { it.isFile }?.let { runCatching { SkAnimFormat.decode(it.readText()) }.getOrNull() }
            if (current != SkAnimFormat.decode(SkAnimFormat.encode(authored))) {
                file.parentFile.mkdirs()
                file.writeText(SkAnimFormat.encode(authored, compact = true))
                rewritten += file.path
            }
        }
        File(source, "summary.txt").writeText(summary.toString())
        return rewritten
    }

    /** Seconds, sampled every 1/120 s; 0 without a path. */
    fun apexTime(clip: Animation): Float {
        val offsets = clip.rootOffsets ?: return 0f
        val v = Vector3f()
        var best = 0f
        var bestY = Float.NEGATIVE_INFINITY
        val steps = ceil(clip.duration * 120f).toInt().coerceAtLeast(1)
        for (i in 0..steps) {
            val t = clip.duration * i / steps
            offsets.sampleVector3f(t, v)
            if (v.y > bestY) { bestY = v.y; best = t }
        }
        return best
    }

    fun author(spec: MixamoParkourClips.Spec, clip: Animation, target: Skeleton): SkClip {
        val editable = SkAnimFormat.fromAnimation(clip)
        val baked = when {
            spec.rootMotion -> RootMotionBake.bake(editable, clip, target)
            spec.groundFeet -> RootMotionBake.groundHips(editable, clip, target, FEET, spec.keep.start * clip.duration)
            else -> editable
        }
        val start = if (spec.fromApex) apexTime(clip) else spec.keep.start * baked.duration
        val end = spec.keep.endInclusive * baked.duration
        val kept = if (start == 0f && spec.keep.endInclusive == 1f) baked else ClipEditing.trim(baked, start, end)
        val facing = if (spec.turnAround) turnAround(kept, target) else kept
        val flat = if (spec.flatHips) flatHips(facing) else facing
        val bridged = spec.bridges.entries.fold(flat) { made, (bone, part) -> bridge(made, bone, part) }
        val swung = if (spec.pingPong) pingPong(bridged) else bridged
        val reduced = Reduction.reduce(if (spec.duration > 0f) ClipEditing.retimeClip(swung, spec.duration) else swung)
        val base = if (spec.smooth) KeySmoothing.smooth(reduced) else reduced
        val d = base.duration
        return base.copy(
            name = MixamoParkourClips.clipName(spec),
            loop = spec.loop,
            warpWindows = spec.windows.map { it.copy(start = it.start * d, end = it.end * d) },
            ikCurves = spec.curves.map { (chain, keys) ->
                SkIkCurve(chain, smooth = true, keys = keys.map { it.copy(time = it.time * d) })
            },
        )
    }

    private fun checkStartsAtTheApex(spec: MixamoParkourClips.Spec, source: Animation, authored: com.pafoid.skate.engine.animation.edit.SkClip, skeleton: com.pafoid.skate.engine.assets.data.models.animations.Skeleton) {
        val apex = apexTime(source)
        val first = SkAnimFormat.toAnimation(authored, spec.file)
        fun pose(clip: Animation, t: Float) = run {
            clip.update(t, skeleton)
            skeleton.getAllBones().associate { it.name to org.joml.Matrix4f(it.localTransform).getNormalizedRotation(org.joml.Quaternionf()) }
        }
        val want = pose(source, apex)
        val got = pose(first, 0f)
        for (bone in listOf("Spine", "LeftArm", "RightArm", "LeftUpLeg", "RightLeg", "Head")) {
            val dot = kotlin.math.abs(want.getValue(bone).dot(got.getValue(bone)))
            check(dot > 0.999f) { "${spec.file}: $bone at the start is not the apex pose (${source.duration} s source, apex $apex s): $dot" }
        }
    }

    /** The hips translation keeps the first key's height. */
    fun flatHips(clip: SkClip): SkClip {
        val hips = clip.track(HIPS, AnimationPath.TRANSLATION)?.takeIf { it.keys.isNotEmpty() } ?: return clip
        val y = hips.keys.first().value[1]
        val flat = hips.keys.map { k -> k.copy(value = listOf(k.value[0], y, k.value[2])) }
        return clip.withTrack(hips.copy(keys = flat))
    }

    /** [part] is in fractions of the clip; the turn starts and ends without speed. */
    fun bridge(clip: SkClip, bone: String, part: ClosedFloatingPointRange<Float>): SkClip {
        val track = clip.track(bone, AnimationPath.ROTATION)?.takeIf { it.keys.size > 1 } ?: return clip
        val from = track.keys.last { it.time <= part.start * clip.duration + TINY }
        val to = track.keys.first { it.time >= part.endInclusive * clip.duration - TINY }
        fun turn(key: SkKey) = key.value.let { Quaternionf(it[0], it[1], it[2], it[3]) }
        val keys = track.keys.map { key ->
            if (key.time <= from.time || key.time >= to.time) return@map key
            val share = MotionWarp.ease((key.time - from.time) / (to.time - from.time))
            val at = turn(from).slerp(turn(to), share)
            key.copy(value = listOf(at.x, at.y, at.z, at.w))
        }
        return clip.withTrack(track.copy(keys = keys))
    }

    fun turnAround(clip: SkClip, skeleton: Skeleton): SkClip {
        val root = RootBone.resolve(skeleton).orFail()
        val bind = Matrix4f(root.parentModel).mul(root.bindLocal).getNormalizedRotation(Quaternionf())
        val turn = Quaternionf(bind).conjugate().rotateY(Math.PI.toFloat()).mul(bind)
        return clip.mapTracks { track ->
            if (track.bone != root.name || track.path == AnimationPath.SCALE) return@mapTracks track
            check(track.interpolation == InterpolationType.LINEAR) { "${clip.name}: the hips' tangents are not turned" }
            track.copy(keys = track.keys.map { k ->
                val v = k.value
                k.copy(value = if (track.path == AnimationPath.ROTATION) {
                    Quaternionf(turn).mul(Quaternionf(v[0], v[1], v[2], v[3])).let { listOf(it.x, it.y, it.z, it.w) }
                } else {
                    turn.transform(Vector3f(v[0], v[1], v[2])).let { listOf(it.x, it.y, it.z) }
                })
            })
        }
    }

    /** Twice as long: the keys, then the same keys mirrored in time (tangents reversed). */
    fun pingPong(clip: SkClip): SkClip {
        val d = clip.duration
        return clip.copy(duration = 2f * d, tracks = clip.tracks.map { t ->
            val back = t.keys.asReversed().filter { it.time < d - 1e-5f }.map { k ->
                val reversedIn = k.outTangent?.map { -it }
                k.copy(time = 2f * d - k.time, inTangent = reversedIn, outTangent = k.inTangent?.map { -it })
            }
            t.copy(keys = t.keys + back)
        })
    }

    private const val HIPS = "Hips"
    private const val TINY = 1e-4f
    private val FEET = listOf("LeftFoot", "RightFoot")

    private fun describe(spec: MixamoParkourClips.Spec, clip: Animation): String {
        val b = StringBuilder("${spec.source} -> ${spec.file}: ${"%.3f".format(Locale.ROOT, clip.duration)} s, root ${clip.rootOffsetsBone}\n")
        val v = Vector3f()
        for (i in 0..20) {
            val t = clip.duration * i / 20f
            clip.rootOffsets?.sampleVector3f(t, v) ?: v.zero()
            b.append(String.format(Locale.ROOT, "  %3d%%  x %6.2f  y %6.2f  z %6.2f\n", i * 5, v.x, v.y, v.z))
        }
        return b.toString()
    }
}
