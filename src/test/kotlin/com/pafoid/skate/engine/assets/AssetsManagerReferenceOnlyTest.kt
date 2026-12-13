package com.pafoid.skate.engine.assets

import com.pafoid.skate.engine.assets.cooked.BoneData
import com.pafoid.skate.engine.assets.cooked.CookedModel
import com.pafoid.skate.engine.assets.cooked.CookedModelFormat
import com.pafoid.skate.engine.assets.cooked.MaterialData
import com.pafoid.skate.engine.assets.cooked.ModelData
import com.pafoid.skate.engine.assets.cooked.PartData
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.FileNotFoundException

/** No GL context exists in unit tests, so any upload would throw: these pass only if nothing reaches GL or OpenAL. */
class AssetsManagerReferenceOnlyTest {
    @TempDir
    lateinit var dir: File

    private val logger = LoggerService().also { it.consoleSink = { _, _ -> } }
    private val assets = AssetsManager(Serializer(), logger, referenceOnly = true)

    /** Not an image: the bytes are never decoded. */
    private fun file(name: String) = File(dir, name).apply { writeBytes(byteArrayOf(1, 2, 3)) }.path

    private fun skinnedModel(name: String): String {
        val source = file(name)
        val part = PartData(
            "Body", floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f), FloatArray(6), FloatArray(0), FloatArray(9),
            FloatArray(0), FloatArray(0), IntArray(12), FloatArray(12) { if (it % 4 == 0) 1f else 0f }, intArrayOf(0, 1, 2),
            MaterialData(baseColorTexture = "missing.png"),
        )
        val skeleton = BoneData(0, "Hips", Matrix4f(), Matrix4f(), listOf(BoneData(1, "Spine", Matrix4f(), Matrix4f(), emptyList())))
        val cooked = File(CookedModelFormat.cookedPath(source))
        cooked.writeBytes(CookedModelFormat.encode(CookedModel(ModelData(listOf(part), skeleton, 2, emptyMap()), emptyList())))
        File(source).setLastModified(cooked.lastModified() - 10_000)
        return source
    }

    @Test
    fun Textures_StayPathReferences() {
        val path = file("albedo.png")
        val texture = assets.getTexture(path)
        assertEquals(path, texture.filePath)
        assertNull(texture.rhi)
        assertEquals(-1, texture.texId)
        assertSame(texture, assets.getTexture(path))
        assertSame(texture, assets.loadTextureResult(path).getOrNull())
        assertNull(assets.getBundledTexture(Assets.Classpath.DEFAULT_TEXTURE).rhi)
        assertEquals(emptyList<String>(), assets.missingReferences)
    }

    @Test
    fun Models_KeepTheirSkeleton_WithoutMeshesOrTextures() {
        val path = skinnedModel("skater.glb")
        val model = assets.loadModel(path)
        assertEquals(File(path).absolutePath, model.path)
        assertTrue(model.mesh.isEmpty())
        val root = model.skeleton!!.rootBone
        assertEquals(2, model.skeleton!!.boneCount)
        assertEquals(listOf("Hips", "Spine"), listOf(root.name) + root.children.map { it.name })
        assertSame(model, assets.loadModelResult(path).getOrNull())
        assertEquals(emptyList<String>(), assets.missingReferences, "the material's texture is not loaded")
    }

    @Test
    fun Sounds_GetNoBuffer() {
        val path = file("hit.wav")
        val sound = assets.getSound(path)
        assertEquals(path, sound.filePath)
        assertEquals(-1, sound.bufferId)
        assertSame(sound, assets.loadSoundResult(path).getOrNull())
    }

    @Test
    fun MissingFiles_AreReported_AndWarnedOnce() {
        val texture = File(dir, "gone.png").path
        val model = File(dir, "gone.glb").path
        val sound = File(dir, "gone.wav").path
        val clip = File(dir, "gone.fbx").path

        assertEquals(texture, assets.getTexture(texture).filePath, "the reference survives")
        assertFalse(assets.loadTextureResult(texture).isSuccess)
        assertTrue(assets.loadModel(model).mesh.isEmpty())
        assertFalse(assets.loadModelResult(model).isSuccess)
        assertEquals(-1, assets.getSound(sound).bufferId)
        assertThrows<FileNotFoundException> { assets.loadAnimationSync(clip) }
        assertNull(assets.resolveTexture("Assets/Textures/packed.png"))
        assertNull(assets.resolveModel("Assets/Models/packed.glb"))
        assertNull(assets.resolveAnimation("Assets/Animations/packed.fbx"))

        assertEquals(
            listOf(texture, texture, model, model, sound, clip, "Assets/Textures/packed.png", "Assets/Models/packed.glb", "Assets/Animations/packed.fbx"),
            assets.missingReferences,
        )
        assertEquals(7, logger.logs.count { it.level == LogLevel.WARN && it.message.startsWith("Missing asset") })
        assertEquals(emptyList<String>(), logger.logs.filter { it.level == LogLevel.ERROR }.map { it.message })

        assets.clearMissingReferences()
        assertEquals(emptyList<String>(), assets.missingReferences)
    }

    @Test
    fun NewFile_IsPickedUpAfterAMiss() {
        val path = File(dir, "later.png").path
        assets.getTexture(path)
        file("later.png")
        assertNotNull(assets.loadTextureResult(path).getOrNull())
    }
}
