package com.pafoid.skate.engine.assets.loaders

import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.platform.memory.NativeMemory
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AssimpLoaderNamesTest {
    @TempDir
    lateinit var dir: File

    private val previous = RhiContext.device

    @BeforeEach
    fun setUp() { RhiContext.device = FakeRhiDevice() }

    @AfterEach
    fun tearDown() { RhiContext.device = previous }

    private fun loader() = AssimpLoader(TextureLoader(), VAOLoader())

    private fun assertNames(model: `3dModel`) {
        val part = model.mesh.single()
        assertEquals("crate_part", part.name)
        assertEquals("crate_material", part.material.name)
    }

    @Test
    fun LoadFromFile_KeepsPartAndMaterialNames() {
        assertNames(loader().loadModel(GltfFixture.write(dir, "crate", "crate_diff.png").absolutePath))
    }

    @Test
    fun DecodeThenBuild_KeepsPartAndMaterialNames() {
        val gltf = GltfFixture.write(dir, "crate", "crate_diff.png")
        val loader = loader()
        assertNames(loader.buildModel(loader.decodeModel(gltf.absolutePath)))
    }

    @Test
    fun LoadFromMemory_AsPackedGamesDo_KeepsPartAndMaterialNames() {
        val gltf = GltfFixture.write(dir, "crate", "crate_diff.png", embedBuffer = true)
        val bytes = gltf.readBytes()
        assertNames(loader().loadModel(NativeMemory.alloc(bytes.size).put(bytes).flip(), gltf.absolutePath)) // frees the buffer
    }

    @Test
    fun PartsAndMaterialsBuiltInCode_AreUnnamed() {
        assertEquals("", MeshPart().name)
        assertEquals("", Material().name)
    }
}
