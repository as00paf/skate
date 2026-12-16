package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.defaults.clips.ParkourClipBuild
import com.pafoid.skate.engine.assets.defaults.clips.ParkourClips
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Scene generation never loads an asset, so it cannot build these clips: they are engine files kept equal to what
 * their generator builds. When one is missing or out of date it is written again and the test fails: commit it.
 */
class ShowcaseClipsGoldenTest {
    private val SOURCE_FILE = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(ParkourClips.SOURCE)!!).path

    private fun skeleton(path: String) = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel(path).skeleton!!

    private fun generated(): Map<String, SkClip> {
        val james = skeleton("assets/Models/james.glb")
        val walk = AnimationLoader().loadAnimations("assets/Animations/walking.fbx")[0]
        val parkourSource = AnimationLoader().loadAnimations(SOURCE_FILE)
        val parkour = ParkourClipBuild.build(parkourSource, skeleton(SOURCE_FILE), james)
        return mapOf(
            FeatureShowcase.WARP_CLIP_SOURCE to ShowcaseClips.warpClip(walk, james),
            FeatureShowcase.IK_CURVE_CLIP_SOURCE to ShowcaseClips.ikCurveClip(walk),
        ) + ParkourClips.SPECS.zip(parkour).associate { (spec, clip) -> ParkourClips.reference(spec) to clip }
    }

    @Test
    fun EngineClips_MatchTheirGenerators() {
        val rewritten = ArrayList<String>()
        for ((reference, clip) in generated()) {
            val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(reference)!!)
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
        val landing = Vector3f().also { walk.rootOffsets!!.sampleVector3f(0.8f * walk.duration, it) }
        assertEquals(FeatureShowcase.WARP_LANDING.x, landing.x, 1e-3f, "$landing")
        assertEquals(FeatureShowcase.WARP_LANDING.z, landing.z, 1e-3f, "$landing")
    }
}
