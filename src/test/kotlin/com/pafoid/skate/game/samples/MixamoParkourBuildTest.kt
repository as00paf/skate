package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Locale

/**
 * ANI-51: the build step of the Mixamo parkour clips. Runs only when `tools/scripts/mixamo_parkour.sh` has copied the
 * FBX downloads into [MixamoParkourClips.BUILD_DIR] (they are never committed); it is skipped everywhere else (CI).
 * Writes every clip that is missing or differs, then fails so the new files get committed, and writes `summary.txt`
 * (each clip's length and root path) next to the FBX files for placing windows and curves.
 */
class MixamoParkourBuildTest {
    @Test
    fun BuildFromTheDownloads_WritesTheEngineClips() {
        val source = File(MixamoParkourClips.BUILD_DIR)
        assumeTrue(source.isDirectory, "no Mixamo downloads: run tools/scripts/mixamo_parkour.sh")
        val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!
        val rewritten = ArrayList<String>()
        val summary = StringBuilder()
        for (spec in MixamoParkourClips.ALL) {
            val fbx = File(source, spec.source)
            check(fbx.isFile) { "missing download: ${fbx.path}" }
            val clip = AnimationLoader().loadAnimations(fbx.path).single()
            summary.append(describe(spec, clip))
            val authored = MixamoParkourClips.author(spec, clip, james)
            val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(MixamoParkourClips.reference(spec))!!)
            val current = file.takeIf { it.isFile }?.let { runCatching { SkAnimFormat.decode(it.readText()) }.getOrNull() }
            if (current != SkAnimFormat.decode(SkAnimFormat.encode(authored))) {
                file.parentFile.mkdirs()
                file.writeText(SkAnimFormat.encode(authored, compact = true))
                rewritten += file.path
            }
        }
        File(source, "summary.txt").writeText(summary.toString())
        assertEquals(emptyList<String>(), rewritten, "written from the downloads: commit them")
    }

    private fun describe(spec: MixamoParkourClips.Spec, clip: com.pafoid.skate.engine.assets.data.models.animations.Animation): String {
        val b = StringBuilder("${spec.source}: ${"%.3f".format(Locale.ROOT, clip.duration)} s, root ${clip.rootOffsetsBone}\n")
        val v = Vector3f()
        for (i in 0..20) {
            val t = clip.duration * i / 20f
            clip.rootOffsets?.sampleVector3f(t, v) ?: v.zero()
            b.append(String.format(Locale.ROOT, "  %3d%%  x %6.2f  y %6.2f  z %6.2f\n", i * 5, v.x, v.y, v.z))
        }
        return b.toString()
    }
}
