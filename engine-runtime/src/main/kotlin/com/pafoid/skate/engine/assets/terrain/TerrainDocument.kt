package com.pafoid.skate.engine.assets.terrain

import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainLayer
import com.pafoid.skate.engine.ecs.components.TerrainSource
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.defaultTerrainLayers
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.BiomeClimate
import com.pafoid.skate.engine.terrain.BiomePresets
import com.pafoid.skate.engine.terrain.BiomeSource
import com.pafoid.skate.engine.terrain.TerrainRecipe
import com.pafoid.skate.engine.terrain.TerrainStamp
import kotlinx.serialization.Serializable

/**
 * Everything a terrain's heights and look depend on except chunk data, which lives in the region files. No migrations
 * (rule 8): another schema is refused; fields added later with defaults keep the layout, so older files still open.
 */
@Serializable
data class TerrainDocument(
    val schema: Int = CURRENT_SCHEMA,
    val sizeMetres: Float = 256f,
    val sampleSpacing: Float = 1f,
    val heightScaleMetres: Float = 64f,
    val chunkQuads: Int = 64,
    val source: TerrainSource = TerrainSource.PROCEDURAL,
    val recipe: TerrainRecipe = TerrainRecipe(),
    val stamps: List<TerrainStamp> = emptyList(),
    val layers: List<TerrainLayer> = defaultTerrainLayers(),
    val biomes: List<Biome> = BiomePresets.defaults(),
    val biomeSource: BiomeSource = BiomeSource.PROCEDURAL,
    val climate: BiomeClimate = BiomeClimate(),
    val streaming: TerrainStreaming = TerrainStreaming.AUTO,
    val seedName: String = "",
    val seedOffset: Int = 0,
) {
    /** Runtime-only flags (shadows, collider) stay. */
    fun applyTo(terrain: TerrainComponent) {
        terrain.sizeMetres = sizeMetres
        terrain.sampleSpacing = sampleSpacing
        terrain.heightScaleMetres = heightScaleMetres
        terrain.chunkQuads = chunkQuads
        terrain.source = source
        terrain.recipe = recipe
        terrain.stamps.clear(); terrain.stamps.addAll(stamps)
        terrain.layers.clear(); terrain.layers.addAll(layers)
        terrain.biomes.clear(); terrain.biomes.addAll(biomes)
        terrain.biomeSource = biomeSource
        terrain.climate = climate
        terrain.streaming = streaming
        if (seedName.isNotEmpty()) terrain.seedName = seedName
        terrain.seedOffset = seedOffset
    }

    fun encode(): String = engineJson.encodeToString(serializer(), this)

    companion object {
        const val CURRENT_SCHEMA = 1

        fun of(terrain: TerrainComponent): TerrainDocument = TerrainDocument(
            sizeMetres = terrain.sizeMetres,
            sampleSpacing = terrain.sampleSpacing,
            heightScaleMetres = terrain.heightScaleMetres,
            chunkQuads = terrain.chunkQuads,
            source = terrain.source,
            recipe = terrain.recipe,
            stamps = terrain.stamps.toList(),
            layers = terrain.layers.toList(),
            biomes = terrain.biomes.toList(),
            biomeSource = terrain.biomeSource,
            climate = terrain.climate,
            streaming = terrain.streaming,
            seedName = terrain.resolvedSeedName(),
            seedOffset = terrain.seedOffset,
        )

        fun decode(text: String): TerrainDocument {
            val doc = engineJson.decodeFromString(serializer(), text)
            require(doc.schema == CURRENT_SCHEMA) {
                "This terrain was saved with format ${doc.schema} (current $CURRENT_SCHEMA) and can't be opened; recreate it."
            }
            return doc
        }
    }
}
