package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.utils.SkeletonMath
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.abs

/**
 * ANI-53 (GPL-29 a2): the swim states of the skater and humanoid controllers, built from the shipped Mixamo swim clips
 * on James. The state names are the swim requests (`SwimComponent.DEFAULT_ANIMATIONS`).
 */
class SwimControllerTest {
    private val james: Skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!
    private val clips = HashMap<String, Animation>()

    private fun load(path: String): Animation = clips.getOrPut(path) {
        val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(path)!!)
        SkAnimFormat.toAnimation(SkAnimFormat.decode(file.readText()), file.path)
    }

    private fun swimClip(name: String) = load("engine:Animations/Swim/Mixamo/$name.skanim")

    private fun machine(controller: String): Pair<Animator, AnimationStateMachine> {
        val onFoot = listOf("idle_0", "walking", "running", "jump", "falling idle", "skate riding")
        val animator = Animator(animations = onFoot.map { Animation(it, emptyList(), 1f, "$it.fbx") }.toMutableList()).apply { controllerPath = controller }
        assertTrue(animator.resolveController(LoggerService(), james, loadClip = ::load), controller)
        return animator to animator.stateMachine!!
    }

    private fun settle(animator: Animator, machine: AnimationStateMachine, request: String) {
        animator.play(request)
        machine.update(0.01f)
        machine.update(1f)
        assertEquals(request, machine.currentState)
        assertTrue(!machine.isTransitioning)
    }

    private fun clipPose(name: String, normalizedTime: Float): Pose =
        Pose(james.boneCount).also { ClipMotion.of(swimClip(name), james).evaluate(AnimParameters(), normalizedTime, it) }

    private fun assertSamePose(expected: Pose, actual: Pose, what: String) {
        for (bone in listOf("Hips", "Spine", "LeftArm", "RightUpLeg", "Head")) {
            val i = james.getBoneByName(bone)!!.index
            fun q(p: Pose) = Quaternionf(p.rotations[i * 4], p.rotations[i * 4 + 1], p.rotations[i * 4 + 2], p.rotations[i * 4 + 3])
            assertEquals(0f, abs(q(expected).dot(q(actual))) - 1f, 1e-4f, "$what: $bone")
        }
    }

    @ParameterizedTest
    @ValueSource(strings = [EngineDefaults.Animations.SKATER_CONTROLLER, HUMANOID_CONTROLLER])
    fun EachSwimState_PlaysItsClip(controller: String) {
        // Request, swimSpeed, the clip on screen.
        val cases = listOf(
            Triple("swim_tread", 0f, "swim_tread"), Triple("swim_surface", 1f, "swim_surface"),
            Triple("swim_under_idle", 0f, "swim_under_idle"), Triple("swim_under", 1f, "swim_under"),
            Triple("swim_dive_in", 0f, "swim_dive_in"),
        )
        for ((request, speed, clip) in cases) {
            val (animator, machine) = machine(controller)
            machine.parameters.setFloat("swimSpeed", speed)
            settle(animator, machine, request)
            assertSamePose(clipPose(clip, machine.normalizedTime), machine.pose, "$controller $request")
        }
    }

    /**
     * ANI-55: DIVE_IN starts on the apex of the jump: the first pose the state shows is the clip's first frame, the
     * highest point of its hips path (the run-up was cut, `MixamoSwimClips`).
     */
    @ParameterizedTest
    @ValueSource(strings = [EngineDefaults.Animations.SKATER_CONTROLLER, HUMANOID_CONTROLLER])
    fun DiveIn_FirstPose_IsTheApexFrame(controller: String) {
        val (animator, machine) = machine(controller)
        machine.blendOverrides["swim_dive_in"] = 0f
        animator.play("swim_dive_in")
        machine.update(0f)
        assertEquals("swim_dive_in", machine.currentState)
        assertEquals(0f, machine.normalizedTime)
        assertSamePose(clipPose("swim_dive_in", 0f), machine.pose, "$controller first frame")
        val clip = swimClip("swim_dive_in")
        val hips = clip.channels.first { it.targetNodeName.endsWith("Hips") && it.path == com.pafoid.skate.engine.assets.data.models.animations.AnimationPath.TRANSLATION }
        val y = { t: Float -> Vector3f().also { hips.sampler.sampleVector3f(t, it) }.y }
        val start = y(0f)
        for (i in 1..10) assertTrue(y(clip.duration * i / 10f) <= start + 1e-4f, "the hips never rise above the first frame")
    }

    /** Treading and swimming blend by swimSpeed: halfway, the pose sits between the two clips. */
    @Test
    fun SwimSpeed_BlendsTreadingIntoSwimming() {
        val (animator, machine) = machine(HUMANOID_CONTROLLER)
        machine.parameters.setFloat("swimSpeed", 0.5f)
        settle(animator, machine, "swim_surface")
        val i = james.getBoneByName("LeftArm")!!.index
        fun q(p: Pose) = Quaternionf(p.rotations[i * 4], p.rotations[i * 4 + 1], p.rotations[i * 4 + 2], p.rotations[i * 4 + 3])
        val t = machine.normalizedTime
        val tread = q(clipPose("swim_tread", t))
        val swim = q(clipPose("swim_surface", t))
        val now = q(machine.pose)
        val whole = tread.angle().let { Quaternionf(tread).difference(swim, Quaternionf()).angle() }
        assertEquals(whole / 2f, Quaternionf(tread).difference(now, Quaternionf()).angle(), whole * 0.1f + 1e-3f)
    }

    /** The underwater idle is the treading clip played slower; foot IK chains are off in every swim state. */
    @ParameterizedTest
    @ValueSource(strings = [EngineDefaults.Animations.SKATER_CONTROLLER, HUMANOID_CONTROLLER])
    fun SwimStates_TurnTheFootChainsOff_UnderwaterIdleIsSlower(controller: String) {
        val asset = machine(controller).second.controller
        val swim = asset.states.filter { it.name.startsWith("swim_") }
        assertEquals(setOf("swim_tread", "swim_surface", "swim_under_idle", "swim_under", "swim_dive_in"), swim.map { it.name }.toSet())
        for (s in swim) for (chain in listOf("Left foot", "Right foot")) assertEquals(0f, s.ikWeight(chain), "${s.name} $chain")
        assertTrue(asset.states.single { it.name == "swim_under_idle" }.speed < 1f)
        assertEquals(emptyList<String>(), asset.issues(asset.motions.values.flatMap { it.clipNames() }.toSet() + asset.states.map { it.motion }))
    }

    /** One `swim_stroke` per pull: two per loop of the stroke clip, while the hands sweep back; none while treading. */
    @Test
    fun StrokeMarkers_FireOncePerStroke_DuringThePull() {
        val (animator, machine) = machine(EngineDefaults.Animations.SKATER_CONTROLLER)
        machine.parameters.setFloat("swimSpeed", 1f)
        settle(animator, machine, "swim_surface")
        val loop = swimClip("swim_surface").duration
        var strokes = 0
        val dt = 1f / 60f
        repeat((3 * loop / dt).toInt()) {
            machine.update(dt)
            strokes += machine.firedEvents.count { it.name == "swim_stroke" }
        }
        assertEquals(6, strokes, "3 loops, 2 strokes each")

        // At each marker the hands move back toward the hips (the pull).
        val events = machine.controller.states.single { it.name == "swim_surface" }.events
        for (e in events) {
            val before = handReach(e.time - 0.03f)
            val after = handReach(e.time + 0.03f)
            assertTrue(after < before - 0.05f, "pull at ${e.time}: hands $before -> $after")
        }
        assertEquals(events, machine.controller.states.single { it.name == "swim_under" }.events)

        settle(animator, machine, "swim_tread")
        repeat((loop / dt).toInt()) { machine.update(dt); assertTrue(machine.firedEvents.none { it.name == "swim_stroke" }) }
    }

    /** How far forward of the hips the hands are (m, average of both) in the stroke clip at [normalizedTime]. */
    private fun handReach(normalizedTime: Float): Float {
        val pose = clipPose("swim_surface", normalizedTime)
        val locals = Array(james.boneCount) { Matrix4f() }
        val globals = Array(james.boneCount) { Matrix4f() }
        for (i in 0 until james.boneCount) pose.toMatrix(i, locals[i])
        SkeletonMath.computeGlobalTransforms(james.rootBone, locals, globals)
        fun z(bone: String) = globals[james.getBoneByName(bone)!!.index].getTranslation(Vector3f()).z
        return (z("LeftHand") + z("RightHand")) / 2f - z("Hips")
    }

    /** Without a clip loader yet (a skater spawned before its scene opens), the controller still runs: swim states play the rest pose. */
    @Test
    fun NoClipLoader_TheControllerRuns_SwimStatesPlayTheRestPose() {
        val animator = Animator(animations = listOf("idle_0", "walking", "running", "jump", "falling idle", "skate riding")
            .map { Animation(it, emptyList(), 1f, "$it.fbx") }.toMutableList()).apply { controllerPath = HUMANOID_CONTROLLER }
        assertTrue(animator.resolveController(LoggerService(), james, loadClip = null))
        val machine = animator.stateMachine!!
        settle(animator, machine, "swim_surface")
        val rest = Pose(james.boneCount).also { RestMotion.of(james).evaluate(AnimParameters(), 0f, it) }
        assertSamePose(rest, machine.pose, "rest pose")
    }

    /** The swimPitch tilt applies in the four loops (not the authored dive-in) and fades with the state crossfade. */
    @Test
    fun SwimPitch_AppliesInTheSwimLoops_FadingWithTheirStates() {
        val (animator, machine) = machine(EngineDefaults.Animations.SKATER_CONTROLLER)
        val tilt = machine.controller.tilts.single()
        assertEquals("swimPitch", tilt.parameter)
        assertEquals("Hips", tilt.bone)
        assertEquals(0f, machine.stateWeight(tilt.states), "idle")
        animator.play("swim_tread")
        machine.update(0.01f)
        machine.update(0.14f)
        assertEquals(0.5f, machine.stateWeight(tilt.states), 0.05f, "halfway into treading")
        machine.update(1f)
        assertEquals(1f, machine.stateWeight(tilt.states))
        settle(animator, machine, "swim_dive_in")
        assertEquals(0f, machine.stateWeight(tilt.states), "the dive-in keeps its authored arc")
    }
}
