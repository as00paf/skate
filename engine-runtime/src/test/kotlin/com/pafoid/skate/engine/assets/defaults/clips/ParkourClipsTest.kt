package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.abs

class ParkourClipsTest {
    private val sourceFile =
        File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(ParkourClips.SOURCE).orFail()).path

    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
        .loadModel("assets/Models/james.glb").skeleton.orFail()

    private fun shipped(spec: ParkourClips.Spec) =
        EngineDefaults.logicalPath(ParkourClips.reference(spec)).orFail()
            .let { SkAnimFormat.decode(File(EngineDefaults.REPO_ASSETS_DIR, it).readText()) }

    private fun rootMove(spec: ParkourClips.Spec): RootDelta {
        val clip = SkAnimFormat.toAnimation(shipped(spec), spec.file)
        val root = RootBone.resolve(james).orFail()
        val track = RootTrack.of(clip, root.name).orFail()
        val settings = RootMotionSettings(enabled = true, vertical = true)
        return RootMotion.extract(track, root, settings, 0f, clip.duration, false, RootDelta())
    }

    @Test
    fun SourceFile_HasEveryClipInOrder_OnAHumanoidRig() {
        val animations = AnimationLoader().loadAnimations(sourceFile)
        assertEquals(ParkourClips.SPECS.map { it.seconds }, animations.map { Math.round(it.duration * 1000f) / 1000f }, "clips in the script's order")
        assertTrue(animations.all { it.rootOffsetsBone == "Hips" }, "the root movement is on the hips")
        val skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
            .loadModel(sourceFile).skeleton.orFail()
        val slots = skeleton.getAllBones().mapNotNull { HumanoidBone.fromName(it.name) }.toSet()
        assertEquals(emptySet<HumanoidBone>(), HumanoidBone.entries.toSet() - slots, "every humanoid bone maps")
    }

    @Test
    fun ShippedClips_DecodeWithTheirWindowsAndCurves() {
        for (spec in ParkourClips.SPECS) {
            val clip = shipped(spec)
            assertEquals(spec.seconds, clip.duration, 2e-3f, spec.file)
            assertEquals(spec.windows.map { it.name }, clip.warpWindows.map { it.name }, spec.file)
            for ((w, s) in clip.warpWindows.zip(spec.windows)) {
                assertEquals(s.start * clip.duration, w.start, 1e-4f)
                assertEquals(s.end * clip.duration, w.end, 1e-4f)
                assertEquals(s.vertical, w.vertical)
            }
            assertEquals(spec.curves.keys, clip.ikCurves.map { it.chain }.toSet(), spec.file)
            assertTrue(clip.tracks.any { HumanoidBone.fromName(it.bone) == HumanoidBone.LEFT_FOOT }, "retargeted onto James: ${spec.file}")
        }
    }

    @Test
    fun ShippedClips_KeepTheirAuthoredMovement() {
        val climb = rootMove(ParkourClips.SPECS.first { it.source == "ClimbUp_1m" })
        assertEquals(1f, climb.translation.y, 0.05f, "a 1 m climb: ${climb.translation}")
        assertEquals(1.68f, climb.translation.z, 0.05f, "${climb.translation}")
        val roll = rootMove(ParkourClips.SPECS.first { it.source == "Roll" })
        assertTrue(roll.translation.z in 4.5f..5.5f, "the roll goes about 5 m forward: ${roll.translation}")
        val idle = rootMove(ParkourClips.SPECS.first { it.source == "Idle_Loop" })
        assertTrue(idle.translation.length() < 0.01f && abs(idle.yaw) < 0.01f, "the idle stays put: ${idle.translation}")
    }

    @Test
    fun ClimbHands_HoldTheLedgeMidClimb() {
        val clip = shipped(ParkourClips.SPECS.first { it.source == "ClimbUp_1m" })
        val animation = SkAnimFormat.toAnimation(clip, "c.skanim")
        for (hand in listOf("Left hand", "Right hand")) {
            val sampler = animation.ikWeights.getValue(hand)
            assertEquals(0f, com.pafoid.skate.engine.animation.edit.sampleWeight(sampler, 0f), 1e-4f)
            assertEquals(1f, com.pafoid.skate.engine.animation.edit.sampleWeight(sampler, 0.4f * clip.duration), 1e-4f)
            assertEquals(0f, com.pafoid.skate.engine.animation.edit.sampleWeight(sampler, clip.duration), 1e-4f)
        }
    }

    /** Catches a rig change: the shipped clips must be the build of the committed source onto the current James. */
    @Test
    fun ShippedClips_AreTheBuildOfTheSource_OnTheCurrentJames() {
        val source = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
            .loadModel(sourceFile).skeleton.orFail()
        val built = ParkourClipBuild.build(AnimationLoader().loadAnimations(sourceFile), source, james)
        for ((spec, clip) in ParkourClips.SPECS.zip(built)) {
            assertEquals(SkAnimFormat.decode(SkAnimFormat.encode(clip)), shipped(spec), "${spec.file} is stale: rebuild it")
        }
    }
}
