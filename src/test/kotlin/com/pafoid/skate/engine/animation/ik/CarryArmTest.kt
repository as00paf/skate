package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.animation.graph.BoneTiltDef
import com.pafoid.skate.engine.animation.graph.BoneTilts
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** ANI-54 (GPL-29 §6B): the arm holding a carried board, on James walking and swimming. */
class CarryArmTest {
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!
    private val parents = IkPass.parentsOf(james)
    private val walking: Animation = AnimationLoader().loadAnimations("assets/Animations/walking.fbx")[0]
    private val swimming: Animation = SkAnimFormat.toAnimation(SkAnimFormat.decode(File("assets/Animations/Swim/Mixamo/swim_surface.skanim").readText()), "swim_surface.skanim")

    private fun index(name: String) = james.getBoneByName(name)!!.index

    /** The clip's pose at [fraction] of [clip], pitched by [pitch] degrees like a swimmer (GPL-29 swimPitch). */
    private fun pose(clip: Animation, fraction: Float, pitch: Float = 0f): Array<Matrix4f> {
        clip.update(fraction * clip.duration, james)
        val locals = Array(james.boneCount) { Matrix4f() }
        james.getAllBones().forEach { locals[it.index].set(it.localTransform) }
        if (pitch != 0f) BoneTilts.apply(listOf(BoneTiltDef("Hips", "swimPitch")), AnimParameters().apply { setFloat("swimPitch", pitch) }, james, locals)
        return locals
    }

    private fun position(locals: Array<Matrix4f>, bone: String) = IkSolvers.globalOf(parents, locals, index(bone)).getTranslation(Vector3f())

    private fun assertHolds(locals: Array<Matrix4f>, side: CarrySide, what: String) {
        val hand = if (side == CarrySide.RIGHT) "RightHand" else "LeftHand"
        val free = if (side == CarrySide.RIGHT) "Left" else "Right"
        val before = listOf("${free}Shoulder", "${free}Arm", "${free}ForeArm", "${free}Hand", "Spine2", "Head").associateWith { Matrix4f(locals[index(it)]) }
        assertTrue(CarryArm.apply(james, locals, side, 1f), what)
        val grip = CarryArm.grip(james, locals, side)!!
        assertEquals(0f, position(locals, hand).distance(grip), 0.02f, "$what: the hand on the grip")
        for ((bone, m) in before) assertTrue(m.equals(locals[index(bone)], 1e-6f), "$what: $bone keeps the clip")
    }

    @Test
    fun Walking_TheRightHandHoldsTheGrip_TheLeftArmSwingsAsTheClip() {
        for (i in 0 until 10) assertHolds(pose(walking, i / 10f), CarrySide.RIGHT, "walking ${i * 10} %")
    }

    @Test
    fun Swimming_TheHandHoldsTheGrip_EvenPitched() {
        for (pitch in listOf(0f, -40f, 30f)) for (i in 0 until 6) assertHolds(pose(swimming, i / 6f, pitch), CarrySide.RIGHT, "swimming ${i}/6 at $pitch°")
    }

    @Test
    fun LeftSocket_TheLeftArmHolds() {
        for (i in 0 until 5) assertHolds(pose(walking, i / 5f), CarrySide.LEFT, "walking ${i * 20} %")
    }

    /** The grip sits beside the right hip at the hips' height and moves with them, so the board does not swing. */
    @Test
    fun Grip_IsBesideTheHip_AndFollowsTheHips() {
        for (i in 0 until 10) {
            val locals = pose(walking, i / 10f)
            val hips = position(locals, "Hips")
            val grip = CarryArm.grip(james, locals, CarrySide.RIGHT)!!.sub(hips)
            assertTrue(grip.x < -0.15f && grip.y in -0.05f..0.2f && kotlin.math.abs(grip.z) < 0.15f, "beside the right hip: $grip")
        }
        val flat = pose(swimming, 0f)
        val pitched = pose(swimming, 0f, -40f)
        val a = CarryArm.grip(james, flat, CarrySide.RIGHT)!!.sub(position(flat, "Hips"))
        val b = CarryArm.grip(james, pitched, CarrySide.RIGHT)!!.sub(position(pitched, "Hips"))
        // The pitch turns about the side axis: the grip's up and forward part turns by it.
        assertEquals(Math.toRadians(40.0).toFloat(), org.joml.Vector2f(a.y, a.z).angle(org.joml.Vector2f(b.y, b.z)).let { kotlin.math.abs(it) }, 0.05f, "the grip turns with the pitched body")
    }

    @Test
    fun NoWeight_LeavesThePose_HalfWeightGoesPartway() {
        val locals = pose(walking, 0.3f)
        val clip = position(locals, "RightHand")
        assertFalse(CarryArm.apply(james, locals, CarrySide.RIGHT, 0f))
        assertEquals(0f, position(locals, "RightHand").distance(clip), 1e-6f)
        val grip = CarryArm.grip(james, locals, CarrySide.RIGHT)!!
        CarryArm.apply(james, locals, CarrySide.RIGHT, 0.5f)
        val half = position(locals, "RightHand")
        assertTrue(half.distance(grip) < clip.distance(grip) && half.distance(grip) > 0.02f, "partway: $clip -> $half (grip $grip)")
    }

    @Test
    fun Sockets_PickTheirSide() {
        assertEquals(CarrySide.RIGHT, CarrySide.ofSocket("rightHand"))
        assertEquals(CarrySide.LEFT, CarrySide.ofSocket("leftHand"))
        assertEquals(null, CarrySide.ofSocket("back"))
    }
}
