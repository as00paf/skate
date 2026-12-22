package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.CombatAnimation
import com.pafoid.skate.engine.animation.CombatClips
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.systems.CharacterAnimationDriver
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Quaternionf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/** The humanoid controller's combat layers on James, with the shipped clips. */
class CombatControllerTest {
    private val james: Skeleton = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
        .loadModel("assets/Models/james.glb").skeleton.orFail()
    private val clips = HashMap<String, Animation>()

    private fun load(path: String): Animation = clips.getOrPut(path) {
        val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(path).orFail())
        if (file.extension == "skanim") SkAnimFormat.toAnimation(SkAnimFormat.decode(file.readText()), file.path)
        else com.pafoid.skate.engine.assets.loaders.AnimationLoader().loadAnimations(file.path).first()
    }

    private val walking: Animation by lazy { load(EngineDefaults.Animations.WALKING) }

    private val animation = CharacterAnimationComponent()

    private val animator: Animator = Animator(
        animations = (listOf("idle_0", "running", "jump", "falling idle").map { Animation(it, emptyList(), 1f, "$it.fbx") } + walking).toMutableList(),
    ).apply {
        controllerPath = HUMANOID_CONTROLLER
        assertTrue(resolveController(LoggerService(), james, loadClip = ::load))
    }

    private val machine: AnimationStateMachine get() = animator.stateMachine.orFail()

    private fun layer(name: String) = machine.layers[machine.controller.layers.indexOfFirst { it.name == name }]

    private fun layerWeight(name: String) = machine.layerWeight(machine.controller.layers.indexOfFirst { it.name == name })

    /** Written every frame after the request (a request clears last frame's floats), as gameplay does. */
    private var aimPitch = 0f

    /** One frame of gameplay: the base state request and whatever was set on [animation], then the controller. */
    private fun frame(dt: Float, state: String = "walking") {
        animation.request(CharacterMotion(state.uppercase(), animation = state))
        animation.setFloat(CombatAnimation.AIM_PITCH, aimPitch)
        CharacterAnimationDriver.apply(animation, animator)
        machine.update(dt)
    }

    private fun settle(seconds: Float, state: String = "walking") {
        repeat((seconds / STEP).toInt()) { frame(STEP, state) }
    }

    private fun bone(slot: HumanoidBone) = james.getAllBones().first { HumanoidBone.fromName(it.name) == slot }.index

    private fun q(p: Pose, i: Int) = Quaternionf(p.rotations[i * 4], p.rotations[i * 4 + 1], p.rotations[i * 4 + 2], p.rotations[i * 4 + 3])

    /** atan2, not Quaternionf.angle(): acos near w = 1 turns float rounding into ~1e-3 rad. Sign-agnostic (q and -q). */
    private fun angle(a: Quaternionf, b: Quaternionf): Float {
        val d = Quaternionf(a).normalize().difference(Quaternionf(b).normalize(), Quaternionf())
        return 2f * atan2(sqrt(d.x * d.x + d.y * d.y + d.z * d.z), abs(d.w))
    }

    private fun clipPose(name: String, normalizedTime: Float): Pose = Pose(james.boneCount).also {
        val clip = (animator.controllerClips + animator.animations).first { c -> c.name == name }
        ClipMotion.of(clip, james).evaluate(AnimParameters(), normalizedTime, it)
    }

    private fun assertSameRotation(expected: Pose, actual: Pose, slots: List<HumanoidBone>, what: String, tolerance: Float = 1e-3f) {
        for (slot in slots) assertEquals(0f, angle(q(expected, bone(slot)), q(actual, bone(slot))), tolerance, "$what: $slot")
    }

    @Test
    fun Controller_HasNoIssues_AndTheCombatLayers() {
        val asset = machine.controller
        assertEquals(emptyList<String>(), asset.issues((animator.controllerClips + animator.animations).map { it.name }.toSet()))
        assertEquals(listOf(CombatAnimation.UPPER_BODY_LAYER, CombatAnimation.RECOIL_LAYER, CombatAnimation.HIT_LAYER), asset.layers.map { it.name })
        assertEquals(listOf(LayerBlend.OVERRIDE, LayerBlend.ADDITIVE, LayerBlend.ADDITIVE), asset.layers.map { it.blend })
        assertEquals(MaskPreset.UPPER_BODY, asset.layers[0].mask.preset)
        assertEquals(MaskPreset.UPPER_BODY, asset.layers[1].mask.preset)
        assertTrue(asset.layers[2].mask.isFullBody)
        assertEquals(CombatClips.DEATH, asset.states.single { it.name == CombatAnimation.DEATH }.motion)
    }

    @Test
    fun NoCombatInput_LayersStayOff_TheWalkPlaysAlone() {
        settle(1f)
        for (l in machine.controller.layers) assertEquals(0f, layerWeight(l.name), l.name)
        assertSameRotation(clipPose("walking", machine.normalizedTime), machine.pose, listOf(HumanoidBone.SPINE, HumanoidBone.RIGHT_UPPER_ARM, HumanoidBone.LEFT_UPPER_LEG), "walk")
    }

    @Test
    fun Aim_OverridesTheUpperBody_TheLegsKeepWalking() {
        animation.setBool(CombatAnimation.AIM, true)
        settle(1f)
        assertEquals("aim", layer(CombatAnimation.UPPER_BODY_LAYER).currentState)
        assertEquals(1f, layerWeight(CombatAnimation.UPPER_BODY_LAYER), 1e-5f)
        val aim = clipPose(CombatClips.AIM_NEUTRAL, layer(CombatAnimation.UPPER_BODY_LAYER).normalizedTime)
        assertSameRotation(aim, machine.pose, listOf(HumanoidBone.SPINE, HumanoidBone.RIGHT_UPPER_ARM, HumanoidBone.RIGHT_LOWER_ARM, HumanoidBone.HEAD), "aim")
        assertSameRotation(clipPose("walking", machine.normalizedTime), machine.pose, listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.RIGHT_LOWER_LEG, HumanoidBone.HIPS), "walk legs")

        animation.setBool(CombatAnimation.AIM, false)
        settle(1f)
        assertEquals("off", layer(CombatAnimation.UPPER_BODY_LAYER).currentState)
        assertEquals(0f, layerWeight(CombatAnimation.UPPER_BODY_LAYER))
    }

    @Test
    fun AimPitch_BlendsTheAimClips() {
        animation.setBool(CombatAnimation.AIM, true)
        val arm = bone(HumanoidBone.RIGHT_UPPER_ARM)
        for ((pitch, clip) in listOf(CombatAnimation.AIM_PITCH_UP to CombatClips.AIM_UP, CombatAnimation.AIM_PITCH_DOWN to CombatClips.AIM_DOWN)) {
            aimPitch = pitch
            settle(0.5f)
            assertEquals(0f, angle(q(clipPose(clip, 0f), arm), q(machine.pose, arm)), 1e-3f, "at $pitch: $clip")
        }
        aimPitch = CombatAnimation.AIM_PITCH_UP / 2f
        settle(0.5f)
        val up = q(clipPose(CombatClips.AIM_UP, 0f), arm)
        val level = q(clipPose(CombatClips.AIM_NEUTRAL, 0f), arm)
        val whole = angle(level, up)
        assertEquals(whole / 2f, angle(level, q(machine.pose, arm)), whole * 0.05f + 1e-3f, "halfway up")
    }

    /** The recoil is the shot's movement from its first frame, laid over the aim, so a pitched aim keeps its pitch. */
    @Test
    fun Fire_AddsTheRecoilOverAPitchedAim_ThenFadesOut() {
        animation.setBool(CombatAnimation.AIM, true)
        aimPitch = CombatAnimation.AIM_PITCH_DOWN
        settle(1f)
        val aimed = Pose(james.boneCount).also { it.set(machine.pose) }
        animation.trigger(CombatAnimation.FIRE)
        frame(STEP)
        val recoil = layer(CombatAnimation.RECOIL_LAYER)
        assertEquals("fire", recoil.nextState ?: recoil.currentState)
        repeat(10) { frame(STEP) }
        assertEquals("fire", recoil.currentState)
        assertEquals(1f, layerWeight(CombatAnimation.RECOIL_LAYER), 1e-5f)

        val expected = Pose(james.boneCount)
        val delta = Pose(james.boneCount)
        additiveDelta(clipPose(CombatClips.FIRE, 0f), clipPose(CombatClips.FIRE, recoil.normalizedTime), delta)
        addPoseMasked(aimed, delta, 1f, BoneMask.upperBody(james), expected)
        assertSameRotation(expected, machine.pose, listOf(HumanoidBone.SPINE, HumanoidBone.RIGHT_UPPER_ARM, HumanoidBone.RIGHT_HAND), "aim + recoil")
        assertSameRotation(clipPose("walking", machine.normalizedTime), machine.pose, listOf(HumanoidBone.HIPS, HumanoidBone.LEFT_UPPER_LEG), "the legs keep walking")

        settle(1f)
        assertEquals("off", recoil.currentState)
        assertEquals("aim", layer(CombatAnimation.UPPER_BODY_LAYER).currentState, "firing does not stop the aim")
    }

    /** Additive over the whole body: the flinch is added to the walk, which keeps playing underneath. */
    @Test
    fun Hit_AddsTheFlinchOverTheWalk_ThenFadesOut() {
        settle(0.5f)
        animation.trigger(CombatAnimation.HIT)
        repeat(8) { frame(STEP) }
        val hit = layer(CombatAnimation.HIT_LAYER)
        assertEquals("hit", hit.currentState)
        val base = clipPose("walking", machine.normalizedTime)
        val delta = Pose(james.boneCount)
        additiveDelta(clipPose(CombatClips.HIT, 0f), clipPose(CombatClips.HIT, hit.normalizedTime), delta)
        val expected = Pose(james.boneCount)
        addPoseMasked(base, delta, layerWeight(CombatAnimation.HIT_LAYER), null, expected)
        val slots = listOf(HumanoidBone.SPINE, HumanoidBone.CHEST, HumanoidBone.HEAD, HumanoidBone.LEFT_UPPER_LEG)
        assertSameRotation(expected, machine.pose, slots, "walk + flinch")
        assertTrue(slots.any { angle(q(base, bone(it)), q(machine.pose, bone(it))) > 0.05f }, "the flinch shows")

        settle(0.5f)
        assertEquals("off", hit.currentState)
        assertSameRotation(clipPose("walking", machine.normalizedTime), machine.pose, slots, "back to the walk")
    }

    @Test
    fun Melee_SwingsOnce_ThenGoesBackToTheAim() {
        animation.setBool(CombatAnimation.AIM, true)
        settle(0.5f)
        animation.trigger(CombatAnimation.MELEE)
        settle(0.5f)
        val upper = layer(CombatAnimation.UPPER_BODY_LAYER)
        assertEquals("melee", upper.currentState)
        assertSameRotation(clipPose(CombatClips.MELEE, upper.normalizedTime), machine.pose, listOf(HumanoidBone.RIGHT_UPPER_ARM, HumanoidBone.SPINE), "swing")
        settle(1f)
        assertEquals("aim", upper.currentState)
    }

    @Test
    fun Death_PlaysTheClip_AndTurnsTheLayersOff() {
        animation.setBool(CombatAnimation.AIM, true)
        settle(0.5f)
        animation.trigger(CombatAnimation.HIT)
        frame(STEP, CombatAnimation.DEATH)
        settle(1f, CombatAnimation.DEATH)
        assertEquals(CombatAnimation.DEATH, machine.currentState)
        for (l in machine.controller.layers) assertEquals(0f, layerWeight(l.name), l.name)
        assertSameRotation(clipPose(CombatClips.DEATH, machine.normalizedTime), machine.pose, listOf(HumanoidBone.SPINE, HumanoidBone.RIGHT_UPPER_ARM, HumanoidBone.LEFT_UPPER_LEG), "death")
        assertTrue(machine.controller.states.single { it.name == CombatAnimation.DEATH }.let { !it.loop && it.ikWeight("Left foot") == 0f })

        animation.trigger(CombatAnimation.FIRE)
        settle(0.2f, CombatAnimation.DEATH)
        assertEquals("off", layer(CombatAnimation.RECOIL_LAYER).currentState, "no shot while dead")
    }

    private companion object {
        const val STEP = 1f / 60f
    }
}
