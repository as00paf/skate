package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.BiomeClimate
import com.pafoid.skate.engine.terrain.BiomePresets
import com.pafoid.skate.engine.terrain.BiomeSource
import com.pafoid.skate.engine.terrain.TerrainKey
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainRecipe
import com.pafoid.skate.engine.terrain.TerrainRuntime
import com.pafoid.skate.engine.terrain.TerrainStamp
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Square, axis-aligned and centred on the Transform position (rotation ignored). Seeded from the project seed and
 * [seedName], so the same seed gives the same ground everywhere. The collider is a separate `HeightfieldCollider3D`
 * reading [runtime]'s chunks.
 */
@Serializable
data class TerrainComponent(
    /** Rounded up to whole chunks. */
    var sizeMetres: Float = 256f,
    /** 0.5, 1, 2 or 4. */
    var sampleSpacing: Float = 1f,
    /** A recipe height of 1.0 maps to this many metres. */
    var heightScaleMetres: Float = 64f,
    /** Power of two; also the streaming unit. */
    var chunkQuads: Int = 64,
    var source: TerrainSource = TerrainSource.PROCEDURAL,
    var recipe: TerrainRecipe = TerrainPreset.ISLAND.recipe(),
    val stamps: MutableList<TerrainStamp> = mutableListOf(),
    val layers: MutableList<TerrainLayer> = defaultTerrainLayers(),
    /** Empty shades by height and slope only. */
    val biomes: MutableList<Biome> = BiomePresets.defaults(),
    var biomeSource: BiomeSource = BiomeSource.PROCEDURAL,
    var climate: BiomeClimate = BiomeClimate(),
    var streaming: TerrainStreaming = TerrainStreaming.AUTO,
    /**
     * Empty means `"terrain/<entity name>"`, read live. The editor stores the name when it creates a terrain, so
     * renaming or duplicating keeps the ground.
     */
    var seedName: String = "",
    /** 0 keeps the plain seed. */
    var seedOffset: Int = 0,
    /** Runtime UI button that calls [reroll] in Play; empty = none. */
    @GameObjectRef var rerollButton: String = "",
    var castShadows: Boolean = true,
    var collider: Boolean = true,
    /** `.skterrain` asset GUID; empty keeps everything in the scene (procedural only, edits are not saved). */
    var asset: String = "",
) : Component() {

    @Transient
    val runtime: TerrainRuntime = TerrainRuntime()

    /**
     * Never writes [seedName], so loading then saving a scene leaves the file unchanged, and a call before attach does
     * not pin it to "terrain/Terrain".
     */
    fun resolvedSeedName(): String = seedName.ifEmpty { "terrain/" + (gameObject?.name ?: "Terrain") }

    /** NaN or 0 fall back to the default. */
    fun effectiveSize(): Float = finiteOr(sizeMetres, TERRAIN_DEFAULT_SIZE).coerceIn(TERRAIN_MIN_SIZE, TERRAIN_MAX_SIZE)

    /**
     * Coarsened until a non-streamed terrain holds at most [TERRAIN_MAX_RESIDENT_SAMPLES]: 16384 m at 0.5 m would be
     * about 4.3 GB of heights.
     */
    fun effectiveSpacing(): Float {
        val requested = TERRAIN_SPACINGS.minBy { kotlin.math.abs(it - finiteOr(sampleSpacing, 1f)) }
        // A streamed terrain only holds its rings: no cap
        if (streamsAt(requested)) return requested
        val size = effectiveSize()
        for (i in TERRAIN_SPACINGS.indexOf(requested) until TERRAIN_SPACINGS.size) if (terrainSamplesFor(size, TERRAIN_SPACINGS[i]) <= TERRAIN_MAX_RESIDENT_SAMPLES) return TERRAIN_SPACINGS[i]
        return TERRAIN_SPACINGS.last()
    }

    private fun quads(): Int = Integer.highestOneBit(chunkQuads.coerceIn(TERRAIN_MIN_CHUNK_QUADS, TERRAIN_MAX_CHUNK_QUADS))

    private fun streamsAt(spacing: Float): Boolean = when (streaming) {
        TerrainStreaming.OFF -> false
        TerrainStreaming.ON -> true
        TerrainStreaming.AUTO -> {
            val perSide = kotlin.math.ceil(effectiveSize() / (quads() * spacing)).toLong()
            perSide * perSide > TERRAIN_AUTO_STREAMING_CHUNKS
        }
    }

    /** For the inspector. */
    fun spacingCapped(): Boolean = effectiveSpacing() > TERRAIN_SPACINGS.minBy { kotlin.math.abs(it - finiteOr(sampleSpacing, 1f)) }

    /** Extra entries stay in the list (and the file) but are ignored. */
    fun effectiveLayers(): List<TerrainLayer> = layers.take(TERRAIN_MAX_LAYERS)

    /** Every value sanitized, so building never throws on bad input. */
    fun key(projectSeed: Long): TerrainKey = TerrainKey(
        size = effectiveSize(),
        spacing = effectiveSpacing(),
        chunkQuads = Integer.highestOneBit(chunkQuads.coerceIn(TERRAIN_MIN_CHUNK_QUADS, TERRAIN_MAX_CHUNK_QUADS)),
        heightScale = finiteOr(heightScaleMetres, TERRAIN_DEFAULT_HEIGHT_SCALE),
        recipe = if (source == TerrainSource.PROCEDURAL) recipe else TerrainPreset.FLAT.recipe(),
        stamps = stamps.toList(),
        projectSeed = projectSeed,
        seedName = resolvedSeedName(),
        seedOffset = seedOffset,
        biomes = biomes.toList(),
        climate = climate,
        biomeSource = biomeSource,
        streamed = isStreamed(),
    )

    /** ON, or AUTO with more than [TERRAIN_AUTO_STREAMING_CHUNKS] chunks (about 1 km at 1 m spacing). */
    fun isStreamed(): Boolean = streamsAt(effectiveSpacing())

    fun applyPreset(preset: TerrainPreset) {
        recipe = preset.recipe()
    }

    /** Same project seed, new offset. */
    fun reroll() { seedOffset++ }

    override fun reset() {
        sizeMetres = 256f; sampleSpacing = 1f; heightScaleMetres = 64f; chunkQuads = 64
        source = TerrainSource.PROCEDURAL
        recipe = TerrainPreset.ISLAND.recipe()
        stamps.clear()
        layers.clear(); layers.addAll(defaultTerrainLayers())
        biomes.clear(); biomes.addAll(BiomePresets.defaults())
        biomeSource = BiomeSource.PROCEDURAL
        climate = BiomeClimate()
        streaming = TerrainStreaming.AUTO
        seedOffset = 0
        rerollButton = ""
        castShadows = true; collider = true
        asset = ""
        runtime.clear()
    }
}

@Serializable
enum class TerrainSource { PROCEDURAL, DATA }

@Serializable
enum class TerrainStreaming { OFF, ON, AUTO }

/** Triplanar on steep slopes. */
@Serializable
data class TerrainLayer(
    val material: String = "",
    val tilingMetres: Float = 4f,
    val triplanar: Boolean = false,
    /** Empty uses the layer's role in the default set. */
    val surface: String = "",
) {
    fun surfaceType(index: Int): SurfaceType = if (surface.isEmpty()) SurfaceTypes.forLayerRole(index) else SurfaceTypes[surface]
}

const val TERRAIN_DEFAULT_SIZE = 256f
const val TERRAIN_AUTO_STREAMING_CHUNKS = 256L
const val TERRAIN_DEFAULT_HEIGHT_SCALE = 64f

/** 4097², 64 MB of heights. */
const val TERRAIN_MAX_RESIDENT_SAMPLES = 4097L * 4097L

fun terrainSamplesFor(size: Float, spacing: Float): Long {
    val perSide = kotlin.math.ceil(size / spacing).toLong() + 1
    return perSide * perSide
}

private fun finiteOr(v: Float, fallback: Float): Float = if (v.isFinite() && v > 0f) v else fallback

const val TERRAIN_MIN_SIZE = 8f
const val TERRAIN_MAX_SIZE = 16384f
const val TERRAIN_MAX_LAYERS = 8
const val TERRAIN_MIN_CHUNK_QUADS = 8
const val TERRAIN_MAX_CHUNK_QUADS = 256
val TERRAIN_SPACINGS = listOf(0.5f, 1f, 2f, 4f)

/** A 96 m procedural island with the 3 default biomes and one flattened pad at local ([padX], [padZ]) for a ramp. */
/** A 4 km streamed island at 2 m spacing with a flattened skatepark plateau. */
fun bigIslandTerrain(plateauX: Float = 0f, plateauZ: Float = 400f, plateauHeight: Float = 12f): TerrainComponent = TerrainComponent(
    sizeMetres = 4096f,
    sampleSpacing = 2f,
    heightScaleMetres = 140f,
    chunkQuads = 64,
    recipe = TerrainPreset.ISLAND.recipe(),
    stamps = mutableListOf(TerrainStamp(x = plateauX, y = plateauHeight, z = plateauZ, width = 160f, depth = 120f, falloff = 40f, priority = 10)),
    streaming = TerrainStreaming.ON,
    seedName = "terrain/big-island",
)

fun showcaseIslandTerrain(padX: Float = -18f, padZ: Float = 10f, padHeight: Float = 3f): TerrainComponent = TerrainComponent(
    sizeMetres = 96f,
    sampleSpacing = 0.5f,
    heightScaleMetres = 20f,
    chunkQuads = 64,
    recipe = TerrainPreset.SHOWCASE_ISLAND.recipe(),
    stamps = mutableListOf(TerrainStamp(x = padX, y = padHeight, z = padZ, width = 8f, depth = 12f, falloff = 4f)),
    streaming = TerrainStreaming.OFF,
    seedName = "terrain/showcase-island",
)

/** Sand, grass, rock, snow. */
fun defaultTerrainLayers(): MutableList<TerrainLayer> = mutableListOf(
    TerrainLayer(tilingMetres = 4f),
    TerrainLayer(tilingMetres = 6f),
    TerrainLayer(tilingMetres = 8f, triplanar = true),
    TerrainLayer(tilingMetres = 8f),
)
