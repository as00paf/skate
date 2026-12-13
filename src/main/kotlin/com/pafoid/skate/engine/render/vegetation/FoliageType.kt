package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.assets.serialization.engineJson
import kotlinx.serialization.Serializable

@Serializable
enum class FoliageKind {
    /** No LOD, no shadows, never collides. */
    GRASS,

    /** Up to 3 LODs. */
    MESH,
}

/** `wind.glsl` profiles. */
@Serializable
enum class FoliageWindProfile(val shaderValue: Int) { NONE(0), GRASS(1), TREE(2) }

@Serializable
data class FoliageWind(
    val profile: FoliageWindProfile = FoliageWindProfile.GRASS,
    /** 0..1; 1 barely bends. */
    val stiffness: Float = 0.3f,
    /** 0..1. */
    val flutter: Float = 0.5f,
)

@Serializable
data class GrassParams(
    val blades: Int = 7,
    /** Metres. */
    val height: Float = 0.5f,
    /** Metres, at the root. */
    val width: Float = 0.06f,
    /** Metres from the clump centre. */
    val spread: Float = 0.12f,
    /** Linear RGB. */
    val rootColor: List<Float> = listOf(0.16f, 0.30f, 0.07f),
    val tipColor: List<Float> = listOf(0.45f, 0.62f, 0.20f),
    /** Alpha-tested; blank = flat colours. */
    val texture: String = "",
)

/** Drawn while the instance's projected height is at least [minScreenSize] of the viewport. */
@Serializable
data class FoliageLod(val model: String = "", val minScreenSize: Float = 0.1f)

/** Grass never collides. */
@Serializable
enum class FoliageColliderKind { NONE, CAPSULE, FROM_MODEL }

@Serializable
data class FoliageCollider(
    val kind: FoliageColliderKind = FoliageColliderKind.NONE,
    val radius: Float = 0.25f,
    val height: Float = 4f,
)

/** A `.skfoliage` asset. Pointing a foliage layer or a scatter rule at another type swaps the vegetation. */
@Serializable
data class FoliageType(
    val version: Int = CURRENT_VERSION,
    val kind: FoliageKind = FoliageKind.GRASS,
    val grass: GrassParams = GrassParams(),
    /** Finest first. */
    val lods: List<FoliageLod> = emptyList(),
    /** Blank: the last mesh LOD lasts down to [cullScreenSize]. */
    val impostor: String = "",
    /** Fraction of the viewport. */
    val cullScreenSize: Float = 0.01f,
    val wind: FoliageWind = FoliageWind(),
    /** Null: grass never casts, meshes do. LODs ≥ 2 never cast. */
    val castShadows: Boolean? = null,
    val collider: FoliageCollider = FoliageCollider(),
    /** Blank: the model's own materials. */
    val material: String = "",
    /** 0..1, seeded per instance. */
    val tintVariation: Float = 0.15f,
) {
    val casts: Boolean get() = castShadows ?: (kind == FoliageKind.MESH)

    /** At most [MAX_LODS], with a model. */
    fun effectiveLods(): List<FoliageLod> = lods.filter { it.model.isNotBlank() }.take(MAX_LODS)

    fun toJson(): String = engineJson.encodeToString(serializer(), this)

    companion object {
        const val CURRENT_VERSION = 1
        const val EXTENSION = "skfoliage"
        const val MAX_LODS = 3

        /** Used by a layer with no type and as the default layer of a new patch. */
        const val DEFAULT_GRASS_ID = "engine:foliage/grass"
        val DEFAULT_GRASS = FoliageType()

        fun fromJson(text: String): FoliageType {
            val type = engineJson.decodeFromString(serializer(), text)
            require(type.version <= CURRENT_VERSION) { "Foliage version ${type.version} is newer than supported $CURRENT_VERSION" }
            return type
        }
    }
}
