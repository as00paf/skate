package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.gameplay.LocomotionConfig
import com.pafoid.skate.engine.gameplay.PostureMath
import io.mockk.mockk
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.abs

class CrouchClipsTest {
    private val sourceFile = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(CrouchClips.SOURCE)!!).path

    private fun skeleton(path: String): Skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel(path).skeleton!!

    private val james = skeleton("assets/Models/james.glb")

    private fun file(spec: CrouchClips.Spec) = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(spec.reference)!!)

    private fun shipped(spec: CrouchClips.Spec): SkClip = SkAnimFormat.decode(file(spec).readText())

    @Test
    fun SourceFile_HasEveryClipInOrder() {
        val animations = AnimationLoader().loadAnimations(sourceFile)
        assertEquals(CrouchClips.SPECS.map { it.seconds }, animations.map { Math.round(it.duration * 1000f) / 1000f }, "clips in the script's order")
    }

    /** Writes a missing or stale clip again, then fails so it gets committed. Also catches a change to James. */
    @Test
    fun ShippedClips_AreTheBuildOfTheSource_OnTheCurrentJames() {
        val built = CrouchClips.build(AnimationLoader().loadAnimations(sourceFile), skeleton(sourceFile), james)
        val rewritten = ArrayList<String>()
        for ((spec, clip) in CrouchClips.SPECS.zip(built)) {
            val f = file(spec)
            val current = f.takeIf { it.isFile }?.let { runCatching { SkAnimFormat.decode(it.readText()) }.getOrNull() }
            if (current != SkAnimFormat.decode(SkAnimFormat.encode(clip))) {
                f.parentFile.mkdirs()
                f.writeText(SkAnimFormat.encode(clip, compact = true))
                rewritten += f.path
            }
        }
        assertEquals(emptyList<String>(), rewritten, "written again from the source: commit them")
    }

    @Test
    fun ShippedClips_LoopOnJamesBones_AndPlayInPlace() {
        val root = requireNotNull(RootBone.resolve(james))
        for (spec in CrouchClips.SPECS) {
            val clip = shipped(spec)
            assertEquals(spec.name, clip.name)
            assertTrue(clip.loop, spec.name)
            assertEquals(spec.seconds, clip.duration, 2e-3f, spec.name)
            assertTrue(clip.tracks.all { james.getBoneByName(it.bone) != null }, "${spec.name}: on James' bone names")
            assertTrue(clip.tracks.any { HumanoidBone.fromName(it.bone) == HumanoidBone.LEFT_FOOT }, spec.name)
            val animation = SkAnimFormat.toAnimation(clip, spec.reference)
            val track = RootTrack.of(animation, root.name)
            val move = if (track == null) RootDelta() else
                RootMotion.extract(track, root, RootMotionSettings(enabled = true), 0f, animation.duration, false, RootDelta())
            assertTrue(abs(move.translation.x) < 0.05f && abs(move.translation.z) < 0.05f, "${spec.name} stays put: ${move.translation}")
        }
    }

    @Test
    fun ShippedClips_FeetOnTheFloor_HipsLoweredIntoTheCrouch() {
        val parents = IkPass.parentsOf(james)
        val locals = Array(james.boneCount) { Matrix4f() }
        fun height(bone: String, bind: Boolean): Float {
            james.getAllBones().forEach { locals[it.index].set(if (bind) it.bindLocalTransform else it.localTransform) }
            return IkSolvers.globalOf(parents, locals, requireNotNull(james.getBoneByName(bone)) { bone }.index).m31()
        }
        val bindFoot = minOf(height("LeftFoot", bind = true), height("RightFoot", bind = true))
        val bindHips = height("Hips", bind = true)
        for (spec in CrouchClips.SPECS) {
            val clip = SkAnimFormat.toAnimation(shipped(spec), spec.reference)
            for (f in listOf(0f, 0.25f, 0.5f, 0.75f)) {
                clip.update(f * clip.duration, james)
                val foot = minOf(height("LeftFoot", bind = false), height("RightFoot", bind = false))
                val hips = height("Hips", bind = false)
                assertEquals(bindFoot, foot, 0.06f, "${spec.name} at $f: the lower foot stands on the floor")
                assertTrue(hips < bindHips - 0.2f, "${spec.name} at $f: crouched, hips at $hips (standing: $bindHips)")
            }
        }
    }

    /** The Animator plays the first clip whose name holds the request. */
    @Test
    fun LocomotionCrouchKeys_AskForTheseClips() {
        val defaults = LocomotionConfig.DEFAULT_ANIMATIONS
        val names = CrouchClips.SPECS.map { it.name } + MixamoParkourClips.SPECS.map(MixamoParkourClips::clipName) +
            listOf("walking", "idle_0", "running", "jump", "falling idle", "hard landing")
        assertEquals(CrouchClips.IDLE, names.first { it.contains(defaults.getValue(PostureMath.CROUCH_IDLE), ignoreCase = true) })
        assertEquals(CrouchClips.WALK, names.first { it.contains(defaults.getValue(PostureMath.CROUCH_WALK), ignoreCase = true) })
        assertEquals("walking", names.first { it.contains(defaults.getValue("WALK"), ignoreCase = true) })
        assertEquals("idle_0", names.first { it.contains("idle_0", ignoreCase = true) })
    }
}
