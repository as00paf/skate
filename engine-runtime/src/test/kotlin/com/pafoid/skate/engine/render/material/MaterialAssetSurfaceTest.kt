package com.pafoid.skate.engine.render.material

import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class MaterialAssetSurfaceTest {

    @Test
    fun MaterialAsset_WithoutSurfaceField_ReadsAsConcrete() {
        val asset = MaterialAsset.fromJson("""{ "name": "Old", "version": 2 }""")
        assertEquals("concrete", asset.surface)
        assertEquals("concrete", asset.toMaterial { null }.surface)
    }

    @Test
    fun MaterialAsset_SurfaceRoundTripsThroughJsonAndRuntimeMaterial() {
        val asset = MaterialAsset(name = "Ramp", surface = "plywood")
        val back = MaterialAsset.fromJson(asset.toJson())
        assertEquals(asset, back)
        val material = back.toMaterial { null }
        assertEquals("plywood", material.surface)
        assertEquals("plywood", MaterialAsset.from(material, "Ramp").surface)
    }

    @Test
    fun Material_DefaultsToConcreteSurface() {
        assertEquals("concrete", Material().surface)
        assertEquals("concrete", MaterialAsset.from(Material()).surface)
    }

    @Test
    fun ShippedRockMaterial_HasTheRockSurface() {
        val file = EngineDefaultResolver(File(System.getProperty("user.dir"))).resolve(EngineDefaults.Materials.ROCK)!!
        assertEquals("rock", MaterialAsset.load(file).toMaterial { null }.surface)
    }
}
