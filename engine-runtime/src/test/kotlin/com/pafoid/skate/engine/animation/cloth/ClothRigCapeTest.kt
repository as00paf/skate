package com.pafoid.skate.engine.animation.cloth

import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.physics3d.cloth.ClothShape
import com.pafoid.skate.engine.physics3d.cloth.ClothWeightSource
import org.joml.Matrix4f
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A flat cape behind the back, 1 m wide and 1 m long, its top edge at the shoulders. */
class ClothRigCapeTest {
    private val skeleton = Skeleton(
        Bone(0, "Hips").apply {
            inverseBindMatrix.translation(0f, -1f, 0f)
            addChild(Bone(1, "Neck", Matrix4f().translation(0f, 0.5f, 0f)).apply {
                inverseBindMatrix.translation(0f, -1.5f, 0f)
            })
        },
        2,
    )
    private val side = 11

    private fun cape(red: (row: Int) -> Float) = MeshPart(
        vertices = FloatArray(side * side * 3) { i ->
            val v = i / 3
            when (i % 3) {
                0 -> (v % side) / 10f - 0.5f
                1 -> 1.5f - (v / side) / 10f
                else -> -0.2f
            }
        },
        colors = FloatArray(side * side * 4) { i -> if (i % 4 == 0) red(i / 4 / side) else 1f },
        joints = IntArray(side * side * 4) { if (it % 4 == 0) 1 else 0 },
        weights = FloatArray(side * side * 4) { if (it % 4 == 0) 1f else 0f },
    )

    private val profile = ClothProfile(
        rows = 3, columns = 5, shape = ClothShape.PLANE, freeBelowBone = "Neck",
        weightSource = ClothWeightSource.VERTEX_COLOR_R,
    )

    private fun build(part: MeshPart) = ClothRig.build(listOf(part), skeleton, skeleton, profile)

    @Test
    fun PaintedCape_GetsAFlatGridFromEdgeToEdge() {
        val result = build(cape { row -> if (row == 0) 0f else 1f })
        val proxy = (result as ClothRigResult.Built).rig.proxy
        assertEquals(3 to 5, proxy.rows to proxy.columns)
        for (i in 0 until proxy.particleCount) {
            assertEquals(-0.5f + (i % 5) * 0.25f, proxy.positions[i * 3], 1e-4f)
            assertEquals(1.4f - (i / 5) * 0.45f, proxy.positions[i * 3 + 1], 1e-4f)
            assertEquals(-0.2f, proxy.positions[i * 3 + 2], 1e-4f)
            assertEquals(1, proxy.anchorJoints[i * 4], "follows the neck")
        }
    }

    @Test
    fun PaintedWeight_IsTheClothShare() {
        val rig = (build(cape { row -> row / 10f }) as ClothRigResult.Built).rig
        val neck = rig.bodyBones.indexOf(1)
        val skin = rig.skins.single()
        for (v in 0 until side * side) {
            val row = v / side
            if (row >= 5) continue
            val body = (v * 4 until v * 4 + 4).filter { skin.joints[it] == neck }.sumOf { skin.weights[it].toDouble() }
            assertTrue(body >= 1.0 - row / 10.0 - 1e-5, "vertex $v keeps its body share, got $body")
        }
        val hem = (side - 1) * side * 4
        val onNeck = (hem until hem + side * 4).filter { skin.joints[it] == neck && skin.weights[it] > 0f }
        assertTrue(onNeck.isEmpty(), "the hem is all cloth")
    }

    @Test
    fun UnpaintedColours_AreRefused() {
        val result = build(cape { 1f })
        assertTrue("vertex colours" in (result as ClothRigResult.Refused).reason)
    }

    @Test
    fun NothingPaintedAsCloth_IsRefused() {
        val result = build(cape { 0f })
        assertTrue("painted as cloth" in (result as ClothRigResult.Refused).reason)
    }
}
