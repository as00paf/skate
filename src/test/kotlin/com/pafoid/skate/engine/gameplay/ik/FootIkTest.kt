package com.pafoid.skate.engine.gameplay.ik

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkRig
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.physics3d.PhysicsHit
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-40g: foot placement as offsets of the animated feet, the weight ramps and the binder. */
class FootIkTest {

    /** Hips 1 m up with two three-bone legs (knees slightly bent forward); [withRight] false leaves the right leg out. */
    private fun legs(withRight: Boolean = true): Skeleton {
        val hips = Bone(0, "Hips", Matrix4f().translation(0f, 1f, 0f))
        var i = 1
        fun leg(side: String, x: Float) {
            val up = Bone(i++, "${side}UpLeg", Matrix4f().translation(x, -0.05f, 0f)).also(hips::addChild)
            val mid = Bone(i++, "${side}Leg", Matrix4f().translation(0f, -0.44f, 0.05f)).also(up::addChild)
            Bone(i++, "${side}Foot", Matrix4f().translation(0f, -0.44f, -0.05f)).also(mid::addChild)
        }
        leg("Left", 0.1f)
        if (withRight) leg("Right", -0.1f)
        return Skeleton(hips, i)
    }

    private fun bind(skeleton: Skeleton) = skeleton.getAllBones().sortedBy { it.index }.map { Matrix4f(it.localTransform) }.toTypedArray()

    private fun pos(skeleton: Skeleton, locals: Array<Matrix4f>, name: String) =
        IkSolvers.globalOf(IkPass.parentsOf(skeleton), locals, skeleton.getBoneByName(name)!!.index).getTranslation(Vector3f())

    private fun hit(y: Float, x: Float = 0f, z: Float = 0f) = PhysicsHit(null, Vector3f(x, y, z), Vector3f(0f, 1f, 0f), 0.5f)

    // ---- placement -------------------------------------------------------------------------------------------

    @Test
    fun Probe_CastsUnderTheAnimatedFootAndMeasuresTheGroundFromTheFloor() {
        val leg = FootIkLeg()
        var from = Vector3f(); var to = Vector3f()
        val foot = Vector3f(0.3f, 0.12f, -0.4f) // a lifted foot: the probe range stays around the floor, not the foot
        assertTrue(FootPlacement.probe(foot, floorY = 1f, probeUp = 0.4f, probeDown = 0.6f, maxReach = 0.4f, leg = leg) { f, t ->
            from = f; to = t; hit(1.1f, f.x, f.z)
        })
        assertTrue(from.distance(0.3f, 1.4f, -0.4f) < 1e-5f, "probe starts above the floor: $from")
        assertTrue(to.distance(0.3f, 0.4f, -0.4f) < 1e-5f, "and ends below it: $to")
        assertEquals(0.1f, leg.targetOffset, 1e-5f, "ground 10 cm above the floor")
        assertEquals(Vector3f(0.3f, 1.1f, -0.4f), leg.hit)
        assertEquals(foot, leg.foot)
    }

    @Test
    fun Probe_NoGroundOrBeyondReachIsInvalid() {
        val leg = FootIkLeg()
        assertFalse(FootPlacement.probe(Vector3f(), 0f, 0.4f, 0.6f, 0.4f, leg) { _, _ -> null })
        assertFalse(FootPlacement.probe(Vector3f(), 0f, 0.4f, 0.6f, 0.2f, leg) { _, _ -> hit(-0.3f) })
        assertFalse(leg.valid)
        assertTrue(FootPlacement.probe(Vector3f(), 0f, 0.4f, 0.6f, 0.4f, leg) { _, _ -> hit(-0.3f) })
        assertEquals(-0.3f, leg.targetOffset, 1e-5f)
    }

    @Test
    fun WeightRamp_CrossesZeroToOneInRampSeconds() {
        assertEquals(0.5f, FootPlacement.weightStep(0f, 1f, 0.075f, 0.15f), 1e-5f)
        assertEquals(1f, FootPlacement.weightStep(0.95f, 1f, 0.1f, 0.15f), 0f)
        assertEquals(0f, FootPlacement.weightStep(0.05f, 0f, 0.1f, 0.15f), 0f)
        assertEquals(1f, FootPlacement.weightStep(0f, 1f, 0.016f, 0f), 0f)
    }

    @Test
    fun SpeedFactor_FullWhenSlowAndFadesOutAboveTheThreshold() {
        assertEquals(1f, FootPlacement.speedFactor(0f, 0.5f, 0.5f))
        assertEquals(1f, FootPlacement.speedFactor(0.5f, 0.5f, 0.5f))
        assertEquals(0.5f, FootPlacement.speedFactor(0.75f, 0.5f, 0.5f), 1e-5f, "smoothstep midpoint")
        assertEquals(0f, FootPlacement.speedFactor(1f, 0.5f, 0.5f))
        assertEquals(0f, FootPlacement.speedFactor(2.5f, 0.5f, 0.5f), "walk speed: the clip as authored")
        assertEquals(0f, FootPlacement.speedFactor(0.6f, 0.5f, 0f), "no fade: off at once")
    }

    @Test
    fun Smooth_EasesTowardTheTarget() {
        assertEquals(0.1f, FootPlacement.smooth(0f, 0.1f, 0.016f, 0f))
        val step = FootPlacement.smooth(0f, 0.1f, 0.08f, 0.08f)
        assertEquals(0.1f * (1f - kotlin.math.exp(-1f)), step, 1e-5f)
    }

    @Test
    fun HipDrop_FollowsTheLowerFootOnlyDownward() {
        assertEquals(-0.08f, FootPlacement.hipDrop(listOf(0.1f, -0.08f), 1f), 1e-6f)
        assertEquals(-0.04f, FootPlacement.hipDrop(listOf(0.1f, -0.08f), 0.5f), 1e-6f)
        assertEquals(0f, FootPlacement.hipDrop(listOf(0.1f, 0.05f), 1f), "higher ground never lifts the pelvis")
        assertEquals(0f, FootPlacement.hipDrop(emptyList(), 1f))
    }

    // ---- binder ----------------------------------------------------------------------------------------------

    @Test
    fun Binder_RegistersRelativeLegsAndThePelvisOnce_AndRebindsOnEdits() {
        val rig = IkRig()
        val skeleton = legs()
        val binder = FootIkBinder()
        val config = LegIk.humanoid()
        val state = ArrayList<FootIkLeg>()
        assertTrue(binder.bind(rig, skeleton, config, "HIPS", state))
        assertFalse(binder.bind(rig, skeleton, config, "HIPS", state), "same setup: nothing to do")

        assertEquals(4, rig.twoBone.size, "a ground and a deck-lock constraint per leg")
        assertTrue(rig.twoBone.filter { it in binder.legs }.all { it.relative })
        assertTrue(rig.twoBone.filter { it in binder.deck }.none { it.relative })
        assertEquals(listOf("LeftUpLeg", "LeftLeg", "LeftFoot"), rig.twoBone[0].let { listOf(it.rootBone, it.midBone, it.endBone) })
        assertEquals("Hips", rig.boneOffsets.single().bone)
        assertEquals(listOf("LeftFoot", "RightFoot"), state.map { it.resolved!!.endBone })

        config.removeAt(1) // an inspector edit, in place
        assertTrue(binder.bind(rig, skeleton, config, "HIPS", state))
        assertEquals(listOf("LeftFoot", "LeftFoot"), rig.twoBone.map { it.endBone }, "the old constraints are gone")
        assertEquals(1, rig.boneOffsets.size)

        binder.detach(rig)
        assertTrue(rig.twoBone.isEmpty() && rig.boneOffsets.isEmpty())
    }

    @Test
    fun Binder_SkipsLegsAndPelvisTheRigLacks() {
        val rig = IkRig()
        val binder = FootIkBinder()
        val state = ArrayList<FootIkLeg>()
        binder.bind(rig, legs(withRight = false), LegIk.humanoid(), "Tail", state)
        assertEquals(listOf("LeftFoot", "LeftFoot"), rig.twoBone.map { it.endBone })
        assertNull(binder.legs[1])
        assertNull(state[1].resolved)
        assertNull(binder.pelvis)
    }

    @Test
    fun LegBones_ResolveBySlotOrName() {
        val skeleton = legs()
        assertEquals("LeftFoot", FootIkLegs.resolve(LegIk("LeftUpLeg", "LEFT_LOWER_LEG", "mixamorig9_LeftFoot"), skeleton)!!.endBone)
        assertNull(FootIkLegs.resolve(LegIk("LeftUpLeg", "LeftLeg", "Tail"), skeleton))
    }

    // ---- solve -----------------------------------------------------------------------------------------------

    @Test
    fun RelativeTarget_KeepsTheAnimatedFootAndOnlyShiftsIt() {
        val skeleton = legs()
        val rig = IkRig()
        FootIkBinder().bind(rig, skeleton, LegIk.humanoid(), "HIPS", ArrayList())
        // A stride: the left foot swung forward by the "animation".
        val stride = bind(skeleton).also { it[skeleton.getBoneByName("LeftUpLeg")!!.index].rotateX(-0.4f) }
        val animated = pos(skeleton, stride, "LeftFoot")

        rig.twoBone[0].weight = 1f
        rig.twoBone[0].target.set(0f, 0f, 0f)
        val flat = Array(stride.size) { Matrix4f(stride[it]) }
        IkPass.apply(rig, skeleton, flat)
        assertTrue(pos(skeleton, flat, "LeftFoot").distance(animated) < 1e-4f, "flat ground: the stride is untouched")

        rig.twoBone[0].target.set(0f, 0.06f, 0f)
        val step = Array(stride.size) { Matrix4f(stride[it]) }
        IkPass.apply(rig, skeleton, step)
        val lifted = pos(skeleton, step, "LeftFoot")
        assertEquals(animated.y + 0.06f, lifted.y, 2e-3f, "on the step")
        assertEquals(animated.x, lifted.x, 2e-3f)
        assertEquals(animated.z, lifted.z, 2e-3f, "still forward: the target follows the animated foot, not a fixed point")
        assertEquals(animated, rig.twoBone[0].sourceEnd)
    }

    @Test
    fun BoneOffset_LowersThePelvisBeforeTheLegsSolve() {
        val skeleton = legs()
        val rig = IkRig()
        val binder = FootIkBinder()
        binder.bind(rig, skeleton, LegIk.humanoid(), "HIPS", ArrayList())
        val rest = bind(skeleton)
        val right = pos(skeleton, rest, "RightFoot")
        binder.pelvis!!.offset.set(0f, -0.08f, 0f)
        binder.pelvis!!.weight = 1f
        rig.twoBone[1].weight = 1f
        rig.twoBone[1].target.set(0f, -0.08f, 0f) // the right foot over a dip

        val locals = Array(rest.size) { Matrix4f(rest[it]) }
        IkPass.apply(rig, skeleton, locals)
        assertEquals(1f - 0.08f, pos(skeleton, locals, "Hips").y, 1e-5f)
        assertEquals(right.y - 0.08f, pos(skeleton, locals, "RightFoot").y, 2e-3f)
        assertEquals(right.y - 0.08f, pos(skeleton, locals, "LeftFoot").y, 1e-5f, "an unweighted leg moves down with the pelvis")
    }
}
