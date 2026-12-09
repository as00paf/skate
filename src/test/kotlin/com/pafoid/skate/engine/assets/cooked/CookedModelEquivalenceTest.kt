package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.loaders.ModelCooker
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

/** AST-72: a model or clip read from its cooked `.skmodel` is the one Assimp reads from the source file. */
class CookedModelEquivalenceTest {
    private var previous: RhiDevice? = null

    @BeforeEach
    fun fakeDevice() {
        previous = RhiContext.device
        RhiContext.device = FakeRhiDevice()
    }

    @AfterEach
    fun restoreDevice() {
        RhiContext.device = previous
    }

    private fun cooked(path: String): CookedModel =
        CookedModelFormat.decode(ModelCooker.cook(File(path)) ?: error("$path did not cook"), path)

    private fun fromCooked(path: String): `3dModel` {
        val builder = ModelBuilder(TextureLoader(), VAOLoader())
        return builder.build(builder.decode(CookedModels.model(cooked(path), path), path))
    }

    private fun assertSameModel(path: String) {
        val expected = AssimpLoader(TextureLoader(), VAOLoader()).loadModel(path)
        val actual = fromCooked(path)
        assertEquals(expected.mesh.size, actual.mesh.size, path)
        expected.mesh.zip(actual.mesh).forEach { (e, a) -> assertSamePart(e, a, path) }
        assertEquals(expected.skeleton?.boneCount, actual.skeleton?.boneCount, path)
        expected.skeleton?.let { assertSameBone(it.rootBone, actual.skeleton!!.rootBone) }
    }

    private fun assertSamePart(e: MeshPart, a: MeshPart, path: String) {
        assertEquals(e.name, a.name, path)
        assertEquals(e, a, "${e.name}: vertex data")
        assertEquals(e.vertexCount, a.vertexCount)
        assertEquals(e.inverseBindMatrices, a.inverseBindMatrices, e.name)
        assertEquals(e.material.name, a.material.name)
        assertEquals(e.material.baseColor, a.material.baseColor)
        assertEquals(e.material.alphaMode, a.material.alphaMode)
        assertEquals(e.material.doubleSided, a.material.doubleSided)
        listOf(
            e.material.baseColorTexture to a.material.baseColorTexture, e.material.normalMap to a.material.normalMap,
            e.material.metallicRoughnessTexture to a.material.metallicRoughnessTexture, e.material.aoTexture to a.material.aoTexture,
            e.material.emissiveTexture to a.material.emissiveTexture,
        ).forEach { (et, at) ->
            assertEquals(et == null, at == null, "${e.name}: texture slots")
            if (et != null) assertEquals(et.width to et.height, at!!.width to at.height)
        }
    }

    private fun assertSameBone(e: Bone, a: Bone) {
        assertEquals(e.index to e.name, a.index to a.name)
        assertEquals(e.bindLocalTransform, a.bindLocalTransform, e.name)
        assertEquals(e.inverseBindMatrix, a.inverseBindMatrix, e.name)
        assertEquals(e.children.map { it.name }, a.children.map { it.name }, e.name)
        e.children.zip(a.children).forEach { (ec, ac) -> assertSameBone(ec, ac) }
    }

    @Test
    fun SkinnedGlb_WithEmbeddedTextures() {
        assertSameModel("assets/Models/james.glb")
        assertTrue(cooked("assets/Models/james.glb").model!!.embedded.isNotEmpty(), "embedded images are cooked in")
    }

    @Test
    fun StaticGlb() = assertSameModel("assets/Models/Foliage/tree_pine_lod0.glb")

    @Test
    fun Obj() = assertSameModel("assets/Models/bench.obj")

    @Test
    fun FbxAnimation_KeepsEveryKey() {
        val path = "assets/Animations/jump.fbx"
        val expected = AnimationLoader().loadAnimations(path)
        val actual = cooked(path)
        assertEquals(expected.size, actual.clips.size)
        expected.zip(actual.clips).forEach { (e, a) -> assertSameClip(e, a) }
    }

    private fun assertSameClip(e: Animation, a: Animation) {
        assertEquals(e.name, a.name)
        assertEquals(e.duration, a.duration)
        assertEquals(e.path, a.path)
        assertEquals(e.channels.size, a.channels.size)
        e.channels.zip(a.channels).forEach { (ec, ac) ->
            assertEquals(ec.targetNodeName to ec.path, ac.targetNodeName to ac.path)
            assertArrayEquals(ec.sampler.times, ac.sampler.times)
            assertArrayEquals(ec.sampler.values, ac.sampler.values)
            assertEquals(ec.sampler.interpolation, ac.sampler.interpolation)
            assertEquals(ec.sampler.componentsPerValue, ac.sampler.componentsPerValue)
        }
        assertEquals(e.rootOffsetsBone, a.rootOffsetsBone)
        assertArrayEquals(e.rootOffsets?.values, a.rootOffsets?.values)
    }
}
