package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.animation.graph.BoneTiltDef
import com.pafoid.skate.engine.animation.graph.BoneTilts
import com.pafoid.skate.engine.animation.hold.PalmGrip
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs

class CarryArmTest {
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
        .loadModel("assets/Models/james.glb").skeleton.orFail()
    private val parents = IkPass.parentsOf(james)
    private val walking: Animation = AnimationLoader().loadAnimations("assets/Animations/walking.fbx")[0]
    private val swimming: Animation = SkAnimFormat.toAnimation(SkAnimFormat.decode(File("assets/Animations/Swim/Mixamo/swim_surface.skanim").readText()), "swim_surface.skanim")

    private fun index(name: String) = james.getBoneByName(name).orFail().index

    /** Pitched by [pitch] degrees like a swimmer. */
    private fun pose(clip: Animation, fraction: Float, pitch: Float = 0f): Array<Matrix4f> {
        clip.update(fraction * clip.duration, james)
        val locals = Array(james.boneCount) { Matrix4f() }
        james.getAllBones().forEach { locals[it.index].set(it.localTransform) }
        if (pitch != 0f) BoneTilts.apply(listOf(BoneTiltDef("Hips", "swimPitch")), AnimParameters().apply { setFloat("swimPitch", pitch) }, james, locals)
        return locals
    }

    private fun position(locals: Array<Matrix4f>, bone: String) = IkSolvers.globalOf(parents, locals, index(bone)).getTranslation(Vector3f())

    private fun palm(locals: Array<Matrix4f>, side: CarrySide): PalmGrip =
        CarryArm.palm(james, Array(locals.size) { IkSolvers.globalOf(parents, locals, it) }, side).orFail()

    private fun assertHolds(locals: Array<Matrix4f>, side: CarrySide, what: String) {
        val free = if (side == CarrySide.RIGHT) "Left" else "Right"
        val before = listOf("${free}Shoulder", "${free}Arm", "${free}ForeArm", "${free}Hand", "Spine2", "Head").associateWith { Matrix4f(locals[index(it)]) }
        val grip = CarryArm.target(james, locals, side).orFail()
        assertTrue(CarryArm.apply(james, locals, side, 1f), what)
        val palm = palm(locals, side)
        assertEquals(0f, palm.position.distance(grip.position), REACH, "$what: the palm where it hangs")
        val turned = Quaternionf(palm.rotation).difference(grip.rotation)
        val off = abs(turned.angle().let { if (it > PI) it - 2f * PI.toFloat() else it })
        assertEquals(0f, off, 0.05f, "$what: palm to the body")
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

    @Test
    fun ThePalm_HangsBesideTheHip_SwingsWithTheWalk_AndTurnsWithASwimmer() {
        val swing = (0 until 10).map { i ->
            val locals = pose(walking, i / 10f)
            val at = CarryArm.target(james, locals, CarrySide.RIGHT).orFail().position.sub(position(locals, "Hips"))
            assertTrue(at.x < -0.2f && at.y in -0.1f..0.1f && abs(at.z) < 0.2f, "beside the right hip: $at")
            at.z
        }
        assertTrue(swing.max() - swing.min() in 0.03f..0.2f, "swings: $swing")

        fun down(pitch: Float) = CarryArm.target(james, pose(swimming, 0f, pitch), CarrySide.RIGHT).orFail().rotation
            .transform(Vector3f(0f, 0f, 1f))
        val turned = Math.toDegrees(down(-60f).angle(down(0f)).toDouble())
        assertEquals(60.0, turned, 12.0, "lies along the pitched body")
    }

    @Test
    fun NoWeight_LeavesThePose_HalfWeightGoesPartway() {
        val locals = pose(walking, 0.3f)
        val clip = palm(locals, CarrySide.RIGHT).position
        val grip = CarryArm.target(james, locals, CarrySide.RIGHT).orFail().position
        assertFalse(CarryArm.apply(james, locals, CarrySide.RIGHT, 0f))
        assertEquals(0f, palm(locals, CarrySide.RIGHT).position.distance(clip), 1e-6f)
        CarryArm.apply(james, locals, CarrySide.RIGHT, 0.5f)
        val half = palm(locals, CarrySide.RIGHT).position
        assertTrue(half.distance(grip) < clip.distance(grip) && half.distance(grip) > 0.02f, "$clip -> $half ($grip)")
    }

    @Test
    fun Sockets_PickTheirSide() {
        assertEquals(CarrySide.RIGHT, CarrySide.ofSocket("rightHand"))
        assertEquals(CarrySide.LEFT, CarrySide.ofSocket("leftHand"))
        assertEquals(null, CarrySide.ofSocket("back"))
    }

    private companion object {
        /** Metres: a stroke lifts the shoulder, and the straight arm then ends a little above the hip. */
        const val REACH = 0.08f
    }
}
