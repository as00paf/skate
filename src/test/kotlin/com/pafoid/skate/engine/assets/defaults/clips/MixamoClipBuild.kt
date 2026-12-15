package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import io.mockk.mockk
import org.joml.Vector3f
import java.io.File
import java.util.Locale

/** Writes `summary.txt` (each source's length and root path) next to the FBX files, for placing windows and curves. */
object MixamoClipBuild {
    fun build(source: File, specs: List<MixamoParkourClips.Spec>): List<String> {
        val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!
        val rewritten = ArrayList<String>()
        val summary = StringBuilder()
        for (spec in specs) {
            val fbx = File(source, spec.source)
            check(fbx.isFile) { "missing download: ${fbx.path}" }
            val clip = AnimationLoader().loadAnimations(fbx.path).single()
            summary.append(describe(spec, clip))
            val authored = MixamoParkourClips.author(spec, clip, james)
            if (spec.fromApex) checkStartsAtTheApex(spec, clip, authored, james)
            val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(MixamoParkourClips.reference(spec))!!)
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

    private fun checkStartsAtTheApex(spec: MixamoParkourClips.Spec, source: Animation, authored: com.pafoid.skate.engine.animation.edit.SkClip, skeleton: com.pafoid.skate.engine.assets.data.models.animations.Skeleton) {
        val apex = MixamoParkourClips.apexTime(source)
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
