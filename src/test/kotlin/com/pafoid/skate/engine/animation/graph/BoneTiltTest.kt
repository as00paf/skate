package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.utils.SkeletonMath
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** ANI-53 (GPL-29): [BoneTilts] turns a bone and its subtree by a parameter, about the bone, in model space. */
class BoneTiltTest {
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!
    private val tilt = BoneTiltDef("Hips", "swimPitch")

    /** James lying in the stroke clip's first frame (head toward +Z). */
    private fun swimming(): Array<Matrix4f> {
        val clip = SkAnimFormat.toAnimation(SkAnimFormat.decode(File("assets/Animations/Swim/Mixamo/swim_surface.skanim").readText()), "swim_surface.skanim")
        clip.update(0f, james)
        return Array(james.boneCount) { Matrix4f() }.also { l -> james.getAllBones().forEach { l[it.index].set(it.localTransform) } }
    }

    private fun global(locals: Array<Matrix4f>, bone: String): Vector3f {
        val globals = Array(james.boneCount) { Matrix4f() }
        SkeletonMath.computeGlobalTransforms(james.rootBone, locals, globals)
        return globals[james.getBoneByName(bone)!!.index].getTranslation(Vector3f())
    }

    private fun pitch(degrees: Float, weight: Float = 1f): Array<Matrix4f> = swimming().also {
        val params = AnimParameters().apply { setFloat("swimPitch", degrees) }
        BoneTilts.apply(listOf(tilt), params, james, it) { weight }
    }

    @Test
    fun SwimPitch_TurnsTheBodyAboutTheHips_NoseUpIsPositive() {
        val flat = swimming()
        val hips = global(flat, "Hips")
        val head = global(flat, "Head").sub(hips)
        for (degrees in listOf(30f, -60f)) {
            val turned = pitch(degrees)
            assertEquals(0f, global(turned, "Hips").distance(hips), 1e-4f, "the hips stay put")
            val now = global(turned, "Head").sub(global(turned, "Hips"))
            assertEquals(Math.toRadians(kotlin.math.abs(degrees).toDouble()).toFloat(), head.angle(now), 0.01f, "$degrees°")
            assertEquals(head.x, now.x, 1e-3f, "around the side axis")
            assertTrue(if (degrees > 0f) now.y > head.y else now.y < head.y, "$degrees°: head ${head.y} -> ${now.y}")
        }
    }

    @Test
    fun ZeroPitchOrZeroWeight_LeavesThePoseAlone() {
        val flat = swimming()
        val params = AnimParameters()
        assertFalse(BoneTilts.apply(listOf(tilt), params, james, flat))
        params.setFloat("swimPitch", 45f)
        assertFalse(BoneTilts.apply(listOf(tilt), params, james, flat) { 0f })
        val half = pitch(40f, weight = 0.5f)
        val head = global(swimming(), "Head").sub(global(swimming(), "Hips"))
        assertEquals(Math.toRadians(20.0).toFloat(), head.angle(global(half, "Head").sub(global(half, "Hips"))), 0.01f, "half weight, half the angle")
    }

    @Test
    fun Bone_ResolvesByHumanoidSlot() {
        assertEquals(james.getBoneByName("Hips"), BoneTilts.resolve(james, "mixamorig:Hips"))
        assertEquals(null, BoneTilts.resolve(james, "NoSuchBone"))
    }
}
