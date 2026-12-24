package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.defaults.clips.ParkourClipBuild
import com.pafoid.skate.engine.assets.defaults.clips.ParkourClips
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class ShowcaseClipsGoldenTest {
    private val sourceFile =
        File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(ParkourClips.SOURCE).orFail()).path

    private fun skeleton(path: String) = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel(path).skeleton.orFail()

    private fun generated(): Map<String, SkClip> {
        val james = skeleton("assets/Models/james.glb")
        val walk = AnimationLoader().loadAnimations("assets/Animations/walking.fbx")[0]
        val parkourSource = AnimationLoader().loadAnimations(sourceFile)
        val parkour = ParkourClipBuild.build(parkourSource, skeleton(sourceFile), james)
        return mapOf(
            FeatureShowcase.WARP_CLIP_SOURCE to ShowcaseClips.warpClip(walk, james),
            FeatureShowcase.IK_CURVE_CLIP_SOURCE to ShowcaseClips.ikCurveClip(walk),
        ) + ParkourClips.SPECS.zip(parkour).associate { (spec, clip) -> ParkourClips.reference(spec) to clip }
    }

    @Test
    fun EngineClips_MatchTheirGenerators() {
        val rewritten = ArrayList<String>()
        for ((reference, clip) in generated()) {
            val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(reference).orFail())
            val current = file.takeIf { it.isFile }?.let { runCatching { SkAnimFormat.decode(it.readText()) }.getOrNull() }
            if (current != SkAnimFormat.decode(SkAnimFormat.encode(clip))) {
                file.parentFile.mkdirs()
                file.writeText(SkAnimFormat.encode(clip, compact = true))
                rewritten += file.path
            }
        }
        assertEquals(emptyList<String>(), rewritten, "written again from their generators: commit them")
    }

    @Test
    fun WarpMarker_IsWhereTheWalkLandsOnItsOwn() {
        val walk = AnimationLoader().loadAnimations("assets/Animations/walking.fbx")[0]
        val landing = Vector3f().also { walk.rootOffsets.orFail().sampleVector3f(0.8f * walk.duration, it) }
        assertEquals(FeatureShowcase.WARP_LANDING.x, landing.x, 1e-3f, "$landing")
        assertEquals(FeatureShowcase.WARP_LANDING.z, landing.z, 1e-3f, "$landing")
    }
}
