package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.prefab.MaterialType
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector4f

internal class WarehouseLooks(private val assetsPrefix: String) {
    val paint get() = Material(roughnessFactor = 0.6f)

    fun indoors(material: Material) = material.copy(aoTexture = texture(WarehouseTextures.SHADE))

    fun concrete() = Material(Texture(filePath = MaterialType.CONCRETE.texturePath)).also {
        it.surface = MaterialType.CONCRETE.surface
    }

    fun indoorConcrete() = indoors(concrete()).also { it.roughnessFactor = 0.6f }

    fun hallConcrete() = RenderComponent(material = indoorConcrete(), textureScale = MODEL_TILE / CONCRETE_TILE)

    fun yardConcrete() = RenderComponent(
        material = concrete().also { it.roughnessFactor = 0.8f }, textureScale = MODEL_TILE / CONCRETE_TILE,
    )

    fun sheet() = Material(
        baseColorTexture = texture(WarehouseTextures.SHEET), normalMap = texture(WarehouseTextures.SHEET_NORMAL),
        roughnessFactor = 0.55f, surface = SurfaceTypes.METAL.id,
    )

    fun picture(name: String) = Material(texture(name), roughnessFactor = 0.8f)

    fun glass() = RenderComponent(
        material = Material(
            baseColor = Vector4f(0.8f, 0.9f, 0.95f, 1f), roughnessFactor = 0.15f, alphaMode = AlphaMode.BLEND,
            transmission = 0.85f, aoTexture = texture(WarehouseTextures.SHADE),
        ),
        castShadow = false,
    )

    fun tarmac() = RenderComponent(
        material = Material(texture(WarehouseTextures.TARMAC), roughnessFactor = 0.9f).also {
            it.surface = SurfaceTypes.ASPHALT.id
        },
        textureScale = MODEL_TILE / CONCRETE_TILE,
    )

    private fun texture(name: String) = Texture(filePath = "${assetsPrefix}Textures/$name")

    companion object {
        const val CONCRETE_TILE = 4f
        private const val MODEL_TILE = 2f
    }
}
