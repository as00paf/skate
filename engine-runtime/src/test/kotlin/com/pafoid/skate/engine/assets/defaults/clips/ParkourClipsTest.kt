package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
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

    private fun heights(clip: Animation, seconds: Float, skeleton: Skeleton): (HumanoidBone) -> Float {
        clip.update(seconds, skeleton)
        val globals = Array(skeleton.boneCount) { Matrix4f() }
        val locals = Array(skeleton.boneCount) { Matrix4f() }
        skeleton.getAllBones().forEach { locals[it.index].set(it.localTransform) }
        val parents = IkPass.parentsOf(skeleton)
        for (i in globals.indices) globals[i].set(IkSolvers.globalOf(parents, locals, i))
        val slots = skeleton.getAllBones()
            .mapNotNull { b -> HumanoidBone.fromName(b.name)?.let { it to b.index } }
            .toMap()
        return { slot -> globals[slots.getValue(slot)].m31() }
    }

    private fun assertStands(what: String, height: (HumanoidBone) -> Float) {
        val hips = height(HumanoidBone.HIPS)
        assertTrue(height(HumanoidBone.HEAD) > hips + 0.4f, "$what: the head is above the hips")
        for (slot in listOf(HumanoidBone.LEFT_FOOT, HumanoidBone.RIGHT_FOOT)) {
            assertTrue(height(slot) < hips - 0.6f, "$what: $slot is under the hips")
        }
        for (slot in listOf(HumanoidBone.LEFT_HAND, HumanoidBone.RIGHT_HAND)) {
            assertTrue(height(slot) < height(HumanoidBone.NECK), "$what: $slot hangs")
        }
    }

    private fun played(source: String): Animation =
        ParkourClips.SPECS.first { it.source == source }.let { SkAnimFormat.toAnimation(shipped(it), it.file) }

    @Test
    fun GltfClip_StandsOnItsOwnSkeleton() {
        val loader = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
        val skeleton = loader.loadModel(sourceFile).skeleton.orFail()
        val idle = AnimationLoader().loadAnimations(sourceFile).last()
        assertStands("the source's idle", heights(idle, 1f, skeleton))
    }

    @Test
    fun ShippedIdle_Stands() {
        val idle = played("Idle_Loop")
        for (f in listOf(0f, 0.25f, 0.5f, 0.75f)) assertStands("idle at $f", heights(idle, f * idle.duration, james))
    }

    @Test
    fun ShippedClimbAndJumps_KeepTheHeadUp() {
        for (source in listOf("ClimbUp_1m", "Jump_Start", "Jump_Loop", "Jump_Land")) {
            val clip = played(source)
            for (f in listOf(0f, 0.25f, 0.5f, 0.75f, 0.95f)) {
                val height = heights(clip, f * clip.duration, james)
                val hips = height(HumanoidBone.HIPS)
                assertTrue(height(HumanoidBone.HEAD) > hips + 0.15f, "$source at $f: the head is above the hips")
                val foot = minOf(height(HumanoidBone.LEFT_FOOT), height(HumanoidBone.RIGHT_FOOT))
                assertTrue(foot < hips - 0.2f, "$source at $f: a foot is under the hips")
            }
        }
    }

    @Test
    fun ShippedRoll_StartsAndEndsUpright_AndGoesOverTheHead() {
        val roll = played("Roll")
        fun headOverHips(f: Float) =
            heights(roll, f * roll.duration, james).let { it(HumanoidBone.HEAD) - it(HumanoidBone.HIPS) }
        assertTrue(headOverHips(0f) > 0.2f, "starts upright")
        assertTrue(headOverHips(0.99f) > 0.2f, "ends upright")
        assertTrue((1..19).minOf { headOverHips(it / 20f) } < -0.2f, "goes over the head")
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
