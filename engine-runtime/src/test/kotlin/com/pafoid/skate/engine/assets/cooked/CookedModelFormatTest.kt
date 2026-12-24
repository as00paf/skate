package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.OutdatedSchemaException
import com.pafoid.skate.testing.orFail
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

class CookedModelFormatTest {
    @TempDir
    lateinit var dir: File

    private val material = MaterialData(
        name = "skin", baseColor = Vector4f(0.5f, 0.25f, 1f, 0.75f), emissive = Vector3f(2f, 0.5f, 0f), doubleSided = true, alphaMode = AlphaMode.MASK,
        alphaCutoff = 0.3f, baseColorTexture = "*0", normalMap = "textures/n.png", aoTexture = "ao.png",
    )
    private val part = PartData(
        name = "body", positions = floatArrayOf(0f, 1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f), texCoords = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f),
        texCoords1 = floatArrayOf(), normals = floatArrayOf(0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f), tangents = floatArrayOf(1f, 0f, 0f, 1f),
        colors = floatArrayOf(), joints = intArrayOf(0, 1, 0, 0), weights = floatArrayOf(0.7f, 0.3f, 0f, 0f),
        indices = intArrayOf(0, 1, 2), material = material,
    )
    private val skeleton = BoneData(
        -1, "Armature", Matrix4f(), Matrix4f(),
        listOf(BoneData(0, "Hips", Matrix4f().translate(0f, 1f, 0f), Matrix4f().translate(0f, -1f, 0f), listOf(
            BoneData(1, "Spine", Matrix4f().rotateX(0.5f), Matrix4f().scale(2f), emptyList()),
        ))),
    )
    private val clip = Animation(
        "walk", listOf(
            AnimationChannel(AnimationSampler(floatArrayOf(0f, 1f), floatArrayOf(0f, 0f, 0f, 1f, 2f, 3f), InterpolationType.LINEAR, 3), "Hips", AnimationPath.TRANSLATION),
            AnimationChannel(AnimationSampler(floatArrayOf(0f), floatArrayOf(0f, 0f, 0f, 1f), InterpolationType.STEP, 4), "Spine", AnimationPath.ROTATION),
        ), 1f, "source",
        rootOffsets = AnimationSampler(floatArrayOf(0f, 1f), floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f), InterpolationType.LINEAR, 3),
        rootOffsetsBone = "Hips",
    )

    private fun cooked() = CookedModel(ModelData(listOf(part), skeleton, 2, mapOf(0 to byteArrayOf(1, 2, 3))), listOf(clip))

    @Test
    fun RoundTrip_KeepsPartsMaterialsSkeletonImagesAndClips() {
        val back = CookedModelFormat.decode(CookedModelFormat.encode(cooked()), "Assets/Models/a.fbx")
        val model = back.model.orFail()
        val p = model.parts.single()
        assertEquals("body", p.name)
        assertArrayEquals(part.positions, p.positions)
        assertArrayEquals(part.texCoords, p.texCoords)
        assertArrayEquals(part.normals, p.normals)
        assertArrayEquals(part.tangents, p.tangents)
        assertArrayEquals(part.joints, p.joints)
        assertArrayEquals(part.weights, p.weights)
        assertArrayEquals(part.indices, p.indices)
        assertEquals(0, p.texCoords1.size)
        with(p.material) {
            assertEquals("skin", name)
            assertEquals(material.baseColor, baseColor)
            assertEquals(material.emissive, emissive)
            assertTrue(doubleSided)
            assertEquals(AlphaMode.MASK, alphaMode)
            assertEquals(0.3f, alphaCutoff)
            assertEquals(listOf("*0", "textures/n.png", "ao.png"), textures)
            assertNull(metallicRoughnessTexture)
        }
        assertEquals(2, model.boneCount)
        val hips = model.skeleton.orFail().children.single()
        assertEquals(-1, model.skeleton.orFail().index)
        assertEquals("Hips", hips.name)
        assertEquals(Matrix4f().translate(0f, -1f, 0f), hips.inverseBind)
        assertEquals(Matrix4f().rotateX(0.5f), hips.children.single().bindLocal)
        assertArrayEquals(byteArrayOf(1, 2, 3), model.embedded[0])

        val c = back.clips.single()
        assertEquals("walk", c.name)
        assertEquals(1f, c.duration)
        assertEquals("Assets/Models/a.fbx", c.path, "the clip gets the runtime path")
        assertEquals(listOf("Hips" to AnimationPath.TRANSLATION, "Spine" to AnimationPath.ROTATION), c.channels.map { it.targetNodeName to it.path })
        assertArrayEquals(clip.channels[0].sampler.values, c.channels[0].sampler.values)
        assertEquals(InterpolationType.STEP, c.channels[1].sampler.interpolation)
        assertEquals(4, c.channels[1].sampler.componentsPerValue)
        assertArrayEquals(clip.rootOffsets.orFail().values, c.rootOffsets.orFail().values)
        assertEquals("Hips", c.rootOffsetsBone)
    }

    @Test
    fun AnimationOnlyFile_HasNoModel() {
        val back = CookedModelFormat.decode(CookedModelFormat.encode(CookedModel(null, listOf(clip))), "jump.fbx")
        assertNull(back.model)
        assertEquals(1, back.clips.size)
        assertThrows<IllegalStateException> { CookedModels.model(back, "jump.fbx") }
    }

    @Test
    fun Decode_RefusesAForeignFile() {
        assertThrows<IOException> { CookedModelFormat.decode("glTF....".toByteArray(), "a.glb") }
    }

    @Test
    fun Decode_RefusesANewerVersion() {
        val bytes = CookedModelFormat.encode(cooked())
        ByteBuffer.wrap(bytes).putInt(4, CookedModelFormat.VERSION + 1)
        val e = assertThrows<IOException> { CookedModelFormat.decode(bytes, "a.glb") }
        assertTrue("newer" in e.message.orFail(), e.message)
    }

    @Test
    fun Decode_RefusesAnOlderVersion_WithOutdatedSchema() {
        val bytes = CookedModelFormat.encode(cooked())
        ByteBuffer.wrap(bytes).putInt(4, 1)
        val e = assertThrows<OutdatedSchemaException> { CookedModelFormat.decode(bytes, "a.glb") }
        assertEquals(FileKind.COOKED_MODEL, e.kind)
        assertEquals(1, e.found)
        assertEquals(CookedModelFormat.VERSION, FileKind.COOKED_MODEL.currentSchema)
    }

    @Test
    fun Decode_RefusesATruncatedFile() {
        val bytes = CookedModelFormat.encode(cooked())
        assertThrows<IOException> { CookedModelFormat.decode(bytes.copyOf(bytes.size / 2), "a.glb") }
        assertThrows<IOException> { CookedModelFormat.decode(bytes.copyOf(6), "a.glb") }
    }

    @Test
    fun CookedPath_IsTheSourcePathPlusSkmodel_ForAssimpFormatsOnly() {
        assertEquals("Assets/Models/a.fbx.skmodel", CookedModelFormat.cookedPath("Assets/Models/a.fbx"))
        listOf("a.obj", "a.FBX", "a.gltf", "a.glb", "a.dae").forEach { assertTrue(CookedModelFormat.isCookable(it), it) }
        listOf("a.skanim", "a.png", "a.skmodel", "fbx").forEach { assertTrue(!CookedModelFormat.isCookable(it), it) }
    }

    @Test
    fun ReadFile_FindsTheCompanion_ButNotAStaleOne() {
        val source = File(dir, "a.fbx").apply { writeText("source") }
        val cookedFile = File(dir, "a.fbx.skmodel").apply { writeBytes(CookedModelFormat.encode(cooked())) }
        source.setLastModified(cookedFile.lastModified() - 2000)
        assertEquals(1, CookedModels.readFile(source.path).orFail().clips.size)

        source.setLastModified(cookedFile.lastModified() + 2000)
        assertNull(CookedModels.readFile(source.path), "a source edited after cooking is read from the source")
        assertNull(CookedModels.readFile(File(dir, "b.fbx").path))
    }
}
