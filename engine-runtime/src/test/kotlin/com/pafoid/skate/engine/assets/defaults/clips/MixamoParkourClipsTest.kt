package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.edit.RootMotionBake
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkKey
import com.pafoid.skate.engine.animation.edit.SkTrack
import com.pafoid.skate.engine.animation.edit.sampleWeight
import com.pafoid.skate.engine.animation.graph.ClipMotion
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.engine.gameplay.traversal.AnimationClipSource
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector2f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class MixamoParkourClipsTest {
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
        .loadModel("assets/Models/james.glb").skeleton.orFail()

    private fun file(spec: MixamoParkourClips.Spec) =
        File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(MixamoParkourClips.reference(spec)).orFail())
    private fun shipped(spec: MixamoParkourClips.Spec) = SkAnimFormat.decode(file(spec).readText())
    private fun spec(source: String) = MixamoParkourClips.SPECS.first { it.source == source }

    private fun rootMove(spec: MixamoParkourClips.Spec): RootDelta {
        val clip = SkAnimFormat.toAnimation(shipped(spec), spec.file)
        val root = RootBone.resolve(james).orFail()
        val track = RootTrack.of(clip, root.name).orFail()
        val settings = RootMotionSettings(enabled = true, vertical = true)
        return RootMotion.extract(track, root, settings, 0f, clip.duration, false, RootDelta())
    }

    @Test
    fun EveryClipShips_WithItsWindowsCurvesAndLoop() {
        for (spec in MixamoParkourClips.ALL) {
            assertTrue(file(spec).isFile, "shipped: ${spec.file} (run tools/scripts/mixamo_parkour.sh)")
            val clip = shipped(spec)
            assertTrue(clip.duration > 0.5f, spec.file)
            assertEquals(spec.loop, clip.loop, spec.file)
            assertEquals(MixamoParkourClips.clipName(spec), clip.name, spec.file)
            assertEquals(spec.windows.map { it.name }, clip.warpWindows.map { it.name }, spec.file)
            for ((w, s) in clip.warpWindows.zip(spec.windows)) {
                assertEquals(s.start * clip.duration, w.start, 1e-4f)
                assertEquals(s.end * clip.duration, w.end, 1e-4f)
                assertEquals(s.vertical, w.vertical)
            }
            assertEquals(spec.curves.keys, clip.ikCurves.map { it.chain }.toSet(), spec.file)
            assertTrue(clip.tracks.any { HumanoidBone.fromName(it.bone) == HumanoidBone.LEFT_FOOT }, "a humanoid clip: ${spec.file}")
        }
    }

    @Test
    fun Clips_KeepTheirAuthoredMovement() {
        val climb = rootMove(spec("Freehang Climb.fbx"))
        assertEquals(1.96f, climb.translation.y, 0.1f, "the climb rises 2 m: ${climb.translation}")
        val vault = rootMove(spec("Vault.fbx"))
        assertEquals(5.8f, Vector2f(vault.translation.x, vault.translation.z).length(), 0.2f, "the vault runs 5.8 m: ${vault.translation}")
        val right = rootMove(spec("Free Hang Hop Right.fbx"))
        val left = rootMove(spec("Free Hang Hop Left.fbx"))
        assertTrue(right.translation.x < -0.6f && left.translation.x > 0.6f, "right hops toward -X, left toward +X: $right / $left")
        val step = rootMove(spec("StepUp.fbx"))
        assertEquals(0.56f, step.translation.y, 0.05f, "a 0.56 m step: ${step.translation}")
        val wall = rootMove(spec("Climbing Up Wall.fbx"))
        assertEquals(1.15f, wall.translation.y, 0.05f, "a wall-climb cycle: ${wall.translation}")
        assertEquals(-1.15f, rootMove(spec("Climbing Down Wall.fbx")).translation.y, 0.05f)
        val hang = rootMove(spec("Hanging Idle.fbx"))
        assertTrue(hang.translation.length() < 0.05f, "the hang stays put: ${hang.translation}")
    }

    @Test
    fun HangingClips_HoldTheLedge_GrabCatchesIt_ClimbLetsGo() {
        fun weight(source: String, chain: String, fraction: Float): Float {
            val clip = shipped(spec(source))
            return sampleWeight(SkAnimFormat.toAnimation(clip, "c.skanim").ikWeights.getValue(chain), fraction * clip.duration)
        }
        assertEquals(1f, weight("Hanging Idle.fbx", "Left hand", 0.5f), 1e-4f)
        assertEquals(0f, weight("Hanging Idle.fbx", "Left foot", 0.5f), 1e-4f, "a free hang: the feet hang loose")
        assertEquals(1f, weight("Jump To Freehang.fbx", "Right hand", 0.2f), 1e-4f, "on its way to the edge")
        assertEquals(1f, weight("Jump To Freehang.fbx", "Right hand", 0.8f), 1e-4f, "caught")
        assertEquals(1f, weight("Freehang Climb.fbx", "Left hand", 0.3f), 1e-4f)
        assertEquals(0f, weight("Freehang Climb.fbx", "Left hand", 0.9f), 1e-4f, "pushed off")
    }

    /** The board carries the body. */
    @Test
    fun SkateClips_PlayInPlace_TheOllieIsTrimmedToThePop() {
        for (spec in MixamoParkourClips.SKATE_SPECS) {
            val move = rootMove(spec)
            assertTrue(kotlin.math.abs(move.translation.x) < 0.05f && kotlin.math.abs(move.translation.z) < 0.05f, "${spec.file} stays put: ${move.translation}")
        }
        assertEquals(0.35f * 2.167f, shipped(MixamoParkourClips.SKATE_SPECS.first { it.name == "ollie" }).duration, 0.05f)
    }

    /** Locomotion and the side wall run move the body; the wall runs keep the hips at one height (gameplay lifts). */
    @Test
    fun PostureAndSideWallRunClips_PlayInPlace_TheWallRunsWithFlatHips() {
        val sources =
            listOf("Running Slide.fbx", "crawl.fbx", "Walking_balanced.fbx", "Wall Run.fbx", "Wall Run_left.fbx")
        for (source in sources) {
            val move = rootMove(spec(source)).translation
            assertTrue(Vector2f(move.x, move.z).length() < 0.05f, "$source stays put: $move")
        }
        for (source in listOf("Wall Run.fbx", "Wall Run_left.fbx")) {
            val hips = requireNotNull(shipped(spec(source)).track("Hips", AnimationPath.TRANSLATION))
            val heights = hips.keys.map { it.value[1] }
            assertTrue(heights.max() - heights.min() < 1e-4f, "$source: $heights")
        }
        assertEquals(listOf(true, true), listOf("crawl.fbx", "Walking_balanced.fbx").map { shipped(spec(it)).loop })
    }

    /** The swing on the bar from Run And Swing, forward then back: the loop starts and ends on the same pose. */
    @Test
    fun MonkeyBars_ASlowedSwingThereAndBack_HandsOnTheBar() {
        val spec = MixamoParkourClips.SPECS.single { it.state == "BARS" }
        val clip = shipped(spec)
        assertEquals(1.7f, clip.duration, 1e-3f)
        assertTrue(clip.loop)
        for (track in clip.tracks.filter { it.keys.size > 1 }) {
            assertEquals(track.keys.first().value, track.keys.last().value, "${track.bone} ${track.path}")
        }
        val move = rootMove(spec).translation
        assertTrue(Vector2f(move.x, move.z).length() < 0.05f, "in place: $move")
        assertEquals(setOf("Left hand", "Right hand"), clip.ikCurves.map { it.chain }.toSet())
    }

    @Test
    fun PingPong_MirrorsTheKeysInTime() {
        val key = { t: Float, v: Float -> SkKey(t, listOf(v, 0f, 0f)) }
        val track = SkTrack("Hips", AnimationPath.TRANSLATION, keys = listOf(key(0f, 1f), key(0.5f, 2f), key(1f, 3f)))
        val clip = SkClip(name = "c", duration = 1f, tracks = listOf(track))
        val swung = MixamoClipBuild.pingPong(clip)
        assertEquals(2f, swung.duration)
        val keys = swung.tracks.single().keys.map { it.time to it.value[0] }
        assertEquals(listOf(0f to 1f, 0.5f to 2f, 1f to 3f, 1.5f to 2f, 2f to 1f), keys)
    }

    @Test
    fun SkaterController_LoadsEveryShippedClip_AndPlaysTheOllieInsteadOfItsPose() {
        val postureClips = listOf("parkour_run_slide.skanim", "parkour_crawl.skanim", "parkour_balance.skanim")
            .map { file -> MixamoParkourClips.reference(MixamoParkourClips.SPECS.single { it.file == file }) }
        val onFoot = listOf("idle_0", "walking", "running", "jump", "falling idle")
        val animator = Animator(animations = onFoot.map { Animation(it, emptyList(), 1f, "$it.fbx") }.toMutableList()).apply {
            controllerPath = Skater.CONTROLLER_PATH
        }
        val loaded = ArrayList<String>()
        val ok = animator.resolveController(LoggerService(), james, loadClip = { path ->
            loaded += path
            val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(path).orFail())
            SkAnimFormat.toAnimation(SkAnimFormat.decode(file.readText()), file.path)
        })
        assertTrue(ok)
        assertEquals((MixamoParkourClips.SKATE_SPECS.map(MixamoParkourClips::reference) + SKATE_CLIPS).toSet() +
            MixamoSwimClips.SPECS.map(MixamoParkourClips::reference) + MixamoParkourClips.reference(MixamoParkourClips.SPECS.single { it.state == "CLIMB_UP" }) +
            CrouchClips.SPECS.map { it.reference } + postureClips, loaded.toSet())
        val machine = animator.stateMachine.orFail()
        val ollie = machine.motionOf("ollie")
        assertTrue(ollie is ClipMotion && ollie.name == "ollie", "plays the clip: $ollie")
    }

    /** The Animator plays the first clip whose name holds the request, so each state's request must find its own clip first. */
    @Test
    fun EachTraversalState_FindsItsOwnClipByName() {
        val onThePole = setOf(TraversalState.POLE.name, TraversalComponent.POLE_SLIDE)
        val states = TraversalComponent.DEFAULT_ANIMATIONS - onThePole - MixamoParkourClips.OWN_STATE_CLIPS.keys
        assertEquals(states.keys, MixamoParkourClips.STATE_CLIPS.keys)
        val names = MixamoParkourClips.SPECS.map(MixamoParkourClips::clipName) + ParkourClips.SPECS.map { it.file.substringBeforeLast('.') } +
            listOf("walking", "idle_0", "running", "jump", "falling idle")
        assertEquals("parkour_step_up", names.single { it.contains("step_up") })
        for ((state, request) in states) {
            assertEquals(MixamoParkourClips.STATE_CLIPS.getValue(state), names.first { it.contains(request, ignoreCase = true) }, "$state asks for \"$request\"")
        }
    }

    /** Built-in paths, used when a clip is missing, must carry the clips' measurements. */
    @Test
    fun TraversalMoves_ReadTheShippedClips_AndTheBuiltInPathsMatchThem() {
        val clips = MixamoParkourClips.SPECS.map { SkAnimFormat.toAnimation(shipped(it), it.file) }
        val source = AnimationClipSource({ clips }, { RootBone.resolve(james) })
        val c = TraversalComponent()
        fun real(key: String, loop: Boolean = false) = source.clip(c.animationOf(key).orFail(), loop).orFail()
        val moves = com.pafoid.skate.engine.gameplay.traversal.MoveClips
        for ((key, builtIn) in listOf("STEP_UP" to moves.STEP_UP, "WALL_RUN" to moves.WALL_RUN, "DROP" to moves.DROP)) {
            val clip = real(key)
            assertEquals(builtIn.duration, clip.duration, 0.1f, key)
            assertEquals(builtIn.windows.map { it.name }, clip.windows.map { it.name }, key)
            for (w in clip.windows) {
                val b = builtIn.window(w.name).orFail()
                assertEquals(b.end, w.end, 0.1f, "$key ${w.name}")
                assertTrue(builtIn.at(b.end).distance(clip.at(w.end)) < 0.15f, "$key at the end of ${w.name}: ${builtIn.at(b.end)} vs ${clip.at(w.end)}")
            }
            assertTrue(builtIn.travel.distance(clip.travel) < 0.15f, "$key: ${builtIn.travel} vs ${clip.travel}")
            assertEquals(0f, clip.travel.x, 1e-6f, "$key: forward and up only")
        }
        assertEquals(moves.WALL_UP.travel.y, real("WALL_CLIMB", loop = true).travel.y, 0.05f)
        assertEquals(moves.WALL_DOWN.travel.y, real("WALL_CLIMB_DOWN", loop = true).travel.y, 0.05f)
        val ladder = real("LADDER", loop = true)
        assertEquals(moves.LADDER.travel.y, ladder.travel.y, 0.03f)
        assertEquals(moves.LADDER.duration, ladder.duration, 0.03f)
        assertTrue(ladder.loop)
    }

    @Test
    fun SkateClips_FeetOfTheFirstFrameOnTheFloor_HipsLoweredIntoTheCrouch() {
        val parents = IkPass.parentsOf(james)
        val locals = Array(james.boneCount) { Matrix4f() }
        fun height(bone: String, bind: Boolean): Float {
            james.getAllBones().forEach { locals[it.index].set(if (bind) it.bindLocalTransform else it.localTransform) }
            return IkSolvers.globalOf(parents, locals, requireNotNull(james.getBoneByName(bone)) { bone }.index).m31()
        }
        val bindFoot = minOf(height("LeftFoot", bind = true), height("RightFoot", bind = true))
        val bindHips = height("Hips", bind = true)
        for (spec in MixamoParkourClips.SKATE_SPECS) {
            assertTrue(spec.groundFeet && !spec.rootMotion, spec.file)
            SkAnimFormat.toAnimation(shipped(spec), spec.file).update(0f, james)
            val foot = minOf(height("LeftFoot", bind = false), height("RightFoot", bind = false))
            val hips = height("Hips", bind = false)
            assertEquals(bindFoot, foot, 0.01f, "${spec.file}: the lower foot stands on the floor")
            assertTrue(hips < bindHips - 0.2f, "${spec.file}: crouched, hips at $hips (standing: $bindHips)")
        }
    }

    @Test
    fun GroundedHipsTrack_LowersTheHipsSoTheLowerFootStandsOnTheFloor() {
        val leg = Bone(1, "LeftFoot", Matrix4f().translation(0f, -0.9f, 0f))
        val hips = Bone(0, "Hips", Matrix4f().translation(0f, 1f, 0f)).also { it.children.add(leg) }
        val skeleton = Skeleton(hips, 2)
        val lifted = floatArrayOf(0f, 0.4f, 0f, 0f, 0.4f, 0f)
        val sampler = AnimationSampler(floatArrayOf(0f, 1f), lifted, InterpolationType.LINEAR, 3)
        val channel = AnimationChannel(sampler, "LeftFoot", AnimationPath.TRANSLATION)
        val clip = Animation("crouch", listOf(channel), 1f, "crouch.skanim")
        val track = requireNotNull(RootMotionBake.groundedHipsTrack(clip, skeleton, listOf("LeftFoot", "NoSuchFoot")))
        assertEquals("Hips", track.bone)
        assertEquals(AnimationPath.TRANSLATION, track.path)
        track.keys.forEach { assertEquals(listOf(0f, -0.4f, 0f), it.value.map { v -> Math.round(v * 1e4f) / 1e4f }) }
        assertEquals(null, RootMotionBake.groundedHipsTrack(clip, skeleton, listOf("NoSuchFoot")), "no foot to ground")
    }

    private companion object {
        val FLIPS = listOf("kickflip", "heelflip", "shove_it", "fs_shove_it", "shove_it_360", "fs_shove_it_360")
        val STEPS = listOf("throw_down", "step_off").flatMap { listOf(it, "${it}_walk", "${it}_run") }
        val LANDINGS = listOf("land", "land_soft", "land_hard", "land_sketchy").flatMap { listOf(it, "${it}_low") }
        val BAILS = listOf("", "_toe", "_heel")
            .flatMap { way -> listOf("", "_walk", "_run").map { "bail_run$way$it" } } +
            listOf("bail_fall", "get_up_front", "get_up_back")
        val MANUALS = listOf("manual", "nose_manual").flatMap { listOf(it, "${it}_flat", "${it}_steep") }
        val GRABS = listOf("melon", "indy", "double", "nose", "tail", "rocket").map { "grab_$it" }
        val GRINDS = GRABS + listOf("grind", "five_o", "nosegrind", "boardslide", "boardslide_back")
        val SKATE_CLIPS = (listOf(
            "ride", "ride_low", "carve_toe", "carve_heel", "push", "push_start", "push_mongo", "push_mongo_start",
            "brake_in", "brake", "brake_out", "crouch", "crouch_low", "ollie_pop", "air",
        ) + LANDINGS + BAILS + FLIPS + FLIPS.map { "late_$it" } + STEPS + GRINDS + MANUALS)
            .map { "engine:Animations/Skate/skate_$it.skanim" }
    }
}
