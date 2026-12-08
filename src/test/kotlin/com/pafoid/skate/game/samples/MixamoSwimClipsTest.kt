package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import io.mockk.mockk
import org.joml.Vector2f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.abs

/** ANI-52 (GPL-29 §6.1): the shipped Mixamo swim clips (built from downloads that are not in the repo). */
class MixamoSwimClipsTest {
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!

    private fun spec(name: String) = MixamoSwimClips.SPECS.single { MixamoParkourClips.clipName(it) == name }
    private fun file(spec: MixamoParkourClips.Spec) = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(MixamoParkourClips.reference(spec))!!)
    private fun shipped(name: String) = SkAnimFormat.decode(file(spec(name)).readText())

    private fun rootMove(name: String): RootDelta {
        val clip = SkAnimFormat.toAnimation(shipped(name), "$name.skanim")
        val root = RootBone.resolve(james)!!
        return RootMotion.extract(RootTrack.of(clip, root.name)!!, root, RootMotionSettings(enabled = true, vertical = true), 0f, clip.duration, false, RootDelta())
    }

    @Test
    fun EveryClipShips_WithItsNameLoopAndLength() {
        val lengths = mapOf("swim_tread" to 3f, "swim_surface" to 4.53f, "swim_under" to 4.53f, "swim_under_idle" to 3f, "swim_dive_in" to 0.533f)
        assertEquals(lengths.keys, MixamoSwimClips.SPECS.map(MixamoParkourClips::clipName).toSet())
        for ((name, length) in lengths) {
            assertTrue(file(spec(name)).isFile, "shipped: $name (run tools/scripts/mixamo_swim.sh)")
            val clip = shipped(name)
            assertEquals(name, clip.name)
            assertEquals(name != "swim_dive_in", clip.loop, "$name loops")
            assertEquals(length, clip.duration, 0.05f, name)
            assertTrue(clip.tracks.any { HumanoidBone.fromName(it.bone) == HumanoidBone.LEFT_FOOT }, "a humanoid clip: $name")
            assertTrue(MixamoParkourClips.reference(spec(name)).startsWith("engine:Animations/Swim/Mixamo/"))
        }
    }

    /** The loops play in place (the swim gameplay moves the body); the dive-in carries its run-up and dive arc. */
    @Test
    fun Loops_PlayInPlace_TheDiveInKeepsItsRootMovement() {
        for (name in listOf("swim_tread", "swim_surface", "swim_under", "swim_under_idle")) {
            val move = rootMove(name).translation
            assertTrue(abs(move.x) < 0.05f && abs(move.z) < 0.05f && abs(move.y) < 0.05f, "$name stays put: $move")
        }
        val dive = rootMove("swim_dive_in").translation
        assertEquals(1.78f, Vector2f(dive.x, dive.z).length(), 0.1f, "from the apex the dive goes 1.8 m on: $dive")
        assertEquals(-1.68f, dive.y, 0.1f, "and drops 1.7 m: $dive")
    }

    /**
     * ANI-55: the dive-in starts at the apex of the jump (the run-up and take-off are cut), where gameplay's dive
     * (GPL-69 [SwimDive]) takes over in the air: its first frame is the clip's highest point, so the dive follows the
     * clip from its start and lasts the whole clip.
     */
    @Test
    fun DiveIn_StartsAtTheApex_WhereGameplayFollowsIt() {
        val clip = SkAnimFormat.toAnimation(shipped("swim_dive_in"), "swim_dive_in.skanim")
        val path = com.pafoid.skate.engine.gameplay.traversal.AnimationClipSource({ listOf(clip) }, { RootBone.resolve(james) }).clip("swim_dive_in", loop = false)!!
        assertEquals(0f, com.pafoid.skate.engine.gameplay.swim.SwimDive.apexTime(path), 1e-4f, "the apex is the first frame")
        assertEquals(clip.duration, com.pafoid.skate.engine.gameplay.swim.SwimDive.length(path), 1e-3f, "the dive plays the whole clip")
        // Falling from the first frame on: no rise left after the cut.
        val early = path.at(0.1f * clip.duration)
        assertTrue(early.y < path.at(0f).y, "falling from the start: ${path.at(0f)} -> $early")
        assertTrue(MixamoSwimClips.SPECS.single { it.file == "swim_dive_in.skanim" }.fromApex)
    }

    /** No breaststroke was supplied: the underwater states play the surface clips under their own names. */
    @Test
    fun UnderwaterClips_AreTheSurfaceClips_UnderTheirOwnNames() {
        for ((under, surface) in listOf("swim_under" to "swim_surface", "swim_under_idle" to "swim_tread")) {
            assertEquals(spec(surface).source, spec(under).source)
            assertEquals(shipped(surface).tracks, shipped(under).tracks, "$under plays $surface's motion")
        }
    }
}
