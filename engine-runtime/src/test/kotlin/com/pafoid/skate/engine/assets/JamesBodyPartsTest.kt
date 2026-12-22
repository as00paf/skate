package com.pafoid.skate.engine.assets

import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.renderer.PartOverrides
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Split into named parts so clothing can hide what it covers. */
class JamesBodyPartsTest {
    /** The engine's loader without a GPU: each part keeps what VAOLoader would upload. */
    private val james = run {
        val vao = mockk<VAOLoader>()
        every { vao.loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            MeshPart(vertices = arg(4), indices = arg(3), joints = arg(8), weights = arg(9), material = arg(10))
        }
        AssimpLoader(mockk(relaxed = true), vao).loadModel(AssetPaths().localPath(EngineDefaults.Models.JAMES))
    }

    private val parts = listOf(
        "head", "torso", "hips",
        "upper_arm_left", "forearm_left", "hand_left", "upper_arm_right", "forearm_right", "hand_right",
        "thigh_left", "shin_left", "foot_left", "thigh_right", "shin_right", "foot_right",
        "headwear",
    )

    @Test
    fun James_ImportsAsNamedBodyParts_WithTheBodyDrawnOnce() {
        assertEquals(parts.sorted(), james.mesh.map { it.name }.sorted())
        // The converted model drew the same 53 878 triangles three times; each now belongs to exactly one part.
        assertEquals(53_878 * 3, james.mesh.sumOf { it.indices.size })
        assertTrue(james.mesh.all { it.material.name == "Ch06_body" }, "${james.mesh.map { it.material.name }.toSet()}")
    }

    @Test
    fun EveryPart_KeepsTheSkin() {
        val skeleton = james.skeleton
        assertNotNull(skeleton)
        assertTrue(skeleton!!.boneCount >= 50, "skinned bones: ${skeleton.boneCount}")
        for (part in james.mesh) {
            assertEquals(part.vertices.size / 3 * 4, part.joints.size, part.name)
            assertTrue(part.weights.any { it > 0f }, "${part.name} is skinned")
            assertTrue(part.joints.all { it in 0 until skeleton.boneCount }, part.name)
        }
    }

    @Test
    fun TheHeadwear_IsTheCapAndHeadphones_AndTheHeadKeepsItsFaceAndEars() {
        fun heights(name: String) = james.mesh.single { it.name == name }.vertices.toList().chunked(3).map { it[1] }
        assertEquals(8_780 * 3, james.mesh.single { it.name == "headwear" }.indices.size)
        assertTrue(heights("headwear").max() > 1.8f && heights("headwear").min() > 1.63f)
        assertTrue(heights("head").max() < 1.735f, "the crown is only under the headwear")
    }

    @Test
    fun HidingTheTorso_HidesOnlyIt() {
        val rc = RenderComponent().apply { hiddenParts += "torso" }
        val hidden = james.mesh.filterNot { PartOverrides.isVisible(rc, it) }.map { it.name }
        assertEquals(listOf("torso"), hidden)
        assertFalse(PartOverrides.isVisible(rc, james.mesh.single { it.name == "torso" }))
        assertTrue(PartOverrides.isVisible(rc, james.mesh.single { it.name == "head" }))
    }
}
