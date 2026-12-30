package com.pafoid.skate.engine.assets

import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.renderer.PartOverrides
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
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
        assertEquals(parts.sorted(), james.mesh.map { it.name }.distinct().sorted())
        assertEquals(53_878 * 3, james.mesh.sumOf { it.indices.size })
    }

    @Test
    fun TheCapAndTheShoes_UseTheSecondAtlasTheyAreMappedOn() {
        val second = james.mesh.filter { it.material.name == "Ch06_body1" }
        val triangles = second.associate { it.name to it.indices.size / 3 }
        val shoes = mapOf("foot_left" to 1_621, "foot_right" to 1_621, "shin_left" to 619, "shin_right" to 619)
        assertEquals(shoes + ("headwear" to 2_020), triangles)
        val first = james.mesh.filter { it !in second && it.material.name != "Ch06_eyelashes" }
        assertTrue(first.all { it.material.name == "Ch06_body" }, "${first.map { it.material.name }.toSet()}")
        assertNotEquals(first[0].material.baseColorTexture, second[0].material.baseColorTexture)
    }

    @Test
    fun TheEyelashes_AreCutOutOfTheFirstAtlasByItsAlpha() {
        val lashes = james.mesh.single { it.material.name == "Ch06_eyelashes" }
        assertEquals("head", lashes.name)
        assertEquals(22 * 32, lashes.indices.size / 3)
        assertEquals(AlphaMode.MASK, lashes.material.alphaMode)
        assertTrue(lashes.material.doubleSided)
        val skin = james.mesh.single { it.name == "head" && it.material.name == "Ch06_body" }
        assertEquals(AlphaMode.OPAQUE, skin.material.alphaMode)
        assertEquals(skin.material.baseColorTexture, lashes.material.baseColorTexture)
    }

    @Test
    fun EveryPart_KeepsTheSkin() {
        val skeleton = james.skeleton
        assertNotNull(skeleton)
        assertTrue(skeleton.orFail().boneCount >= 50, "skinned bones: ${skeleton.boneCount}")
        for (part in james.mesh) {
            assertEquals(part.vertices.size / 3 * 4, part.joints.size, part.name)
            assertTrue(part.weights.any { it > 0f }, "${part.name} is skinned")
            assertTrue(part.joints.all { it in 0 until skeleton.boneCount }, part.name)
        }
    }

    @Test
    fun TheHeadwear_IsTheCapAndHeadphones_AndTheHeadKeepsItsFaceAndEars() {
        fun named(name: String) = james.mesh.filter { it.name == name }
        fun heights(name: String) = named(name).flatMap { it.vertices.toList().chunked(3) }.map { it[1] }
        assertEquals(8_780 * 3, named("headwear").sumOf { it.indices.size })
        assertTrue(heights("headwear").max() > 1.8f && heights("headwear").min() > 1.63f)
        assertTrue(heights("head").max() < 1.735f, "the crown is only under the headwear")
    }

    @Test
    fun HidingTheTorso_HidesOnlyIt() {
        val rc = RenderComponent().apply { hiddenParts += "torso" }
        val hidden = james.mesh.filterNot { PartOverrides.isVisible(rc, it) }.map { it.name }
        assertEquals(listOf("torso"), hidden)
        assertFalse(PartOverrides.isVisible(rc, james.mesh.single { it.name == "torso" }))
        assertTrue(james.mesh.filter { it.name == "head" }.all { PartOverrides.isVisible(rc, it) })
    }
}
