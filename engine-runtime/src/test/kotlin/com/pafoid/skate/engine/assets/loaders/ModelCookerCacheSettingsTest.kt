package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.ModelCollision
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** The ImportCache key of a model covers its baked `.meta` settings and the files it reads beside it. */
class ModelCookerCacheSettingsTest {
    @TempDir
    lateinit var dir: File

    private fun file(name: String, text: String) = File(dir, name).apply { parentFile.mkdirs(); writeText(text) }

    @Test
    fun Obj_CoversItsMtllibs() {
        val obj = file("box.obj", "mtllib box.mtl shared.mtl\nmtllib missing.mtl\nv 0 0 0\n")
        val mtl = file("box.mtl", "newmtl red\nKd 1 0 0\n")
        file("shared.mtl", "newmtl blue\n")
        assertEquals(listOf(mtl, File(dir, "shared.mtl")), ModelCooker.companionFiles(obj))
        val before = ModelCooker.cacheSettings(obj)
        mtl.writeText("newmtl red\nKd 0.5 0 0\n")
        assertNotEquals(before, ModelCooker.cacheSettings(obj))
    }

    @Test
    fun Gltf_CoversItsExternalBuffers_NotDataUris() {
        val gltf = file(
            "m/table.gltf",
            """{"buffers": [{"uri": "table%20data.bin"}, {"uri": "data:application/octet-stream;base64,AAAA"}]}""",
        )
        val bin = File(dir, "m/table data.bin").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertEquals(listOf(bin), ModelCooker.companionFiles(gltf))
        val before = ModelCooker.cacheSettings(gltf)
        bin.writeBytes(byteArrayOf(1, 2, 4))
        assertNotEquals(before, ModelCooker.cacheSettings(gltf))
    }

    @Test
    fun SelfContainedFormats_HaveNoCompanions_AndOnlyBakedSettingsCount() {
        val glb = file("tree.glb", "glTF binary")
        assertEquals(emptyList<File>(), ModelCooker.companionFiles(glb))
        val meta = AssetMeta(guid = AssetId.generate(), importer = "model")
        AssetMeta.write(glb, ModelImportSettings().applyTo(meta))
        val plain = ModelCooker.cacheSettings(glb)
        AssetMeta.write(glb, ModelImportSettings(collision = ModelCollision.MESH).applyTo(meta))
        assertEquals(plain, ModelCooker.cacheSettings(glb), "collision is not baked into the .skmodel")
        AssetMeta.write(glb, ModelImportSettings(scale = 0.01f).applyTo(meta))
        assertNotEquals(plain, ModelCooker.cacheSettings(glb))
    }
}
