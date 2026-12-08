package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.assets.serialization.engineJson
import kotlinx.serialization.Serializable

/** What a [FoliageType] draws (REN-29 §3.2). */
@Serializable
enum class FoliageKind {
    /** The built-in clump mesh ([GrassMeshBuilder]): no LOD, no shadows, never collides. */
    GRASS,

    /** Models (trees, shrubs, rocks) with up to 3 LODs. */
    MESH,
}

/** How a type sways (REN-29 §5.2): `wind.glsl` profiles. */
@Serializable
enum class FoliageWindProfile(val shaderValue: Int) { NONE(0), GRASS(1), TREE(2) }

@Serializable
data class FoliageWind(
    val profile: FoliageWindProfile = FoliageWindProfile.GRASS,
    /** 0..1: how much the wind bends it (1 = barely). */
    val stiffness: Float = 0.3f,
    /** 0..1: leaf and blade flutter. */
    val flutter: Float = 0.5f,
)

/** Parameters of the generated grass clump ([GrassMeshBuilder]). */
@Serializable
data class GrassParams(
    val blades: Int = 7,
    /** Blade height in metres. */
    val height: Float = 0.5f,
    /** Blade width at the root in metres. */
    val width: Float = 0.06f,
    /** Clump radius: blade roots spread this far from the centre (m). */
    val spread: Float = 0.12f,
    /** Linear RGB at the root and at the tip. */
    val rootColor: List<Float> = listOf(0.16f, 0.30f, 0.07f),
    val tipColor: List<Float> = listOf(0.45f, 0.62f, 0.20f),
    /** Optional alpha-tested blade texture; blank = flat colours. */
    val texture: String = "",
)

/** One mesh LOD: drawn while the instance's projected height is at least [minScreenSize] of the viewport. */
@Serializable
data class FoliageLod(val model: String = "", val minScreenSize: Float = 0.1f)

/** Collision of a `MESH` type (REN-28 §7 static colliders); grass never collides. */
@Serializable
enum class FoliageColliderKind { NONE, CAPSULE, FROM_MODEL }

@Serializable
data class FoliageCollider(
    val kind: FoliageColliderKind = FoliageColliderKind.NONE,
    val radius: Float = 0.25f,
    val height: Float = 4f,
)

/**
 * A kind of vegetation (REN-29 §3.2), stored as a `.skfoliage` asset (JSON). Pointing a foliage layer or a scatter rule
 * at another type swaps the vegetation.
 */
@Serializable
data class FoliageType(
    val version: Int = CURRENT_VERSION,
    val kind: FoliageKind = FoliageKind.GRASS,
    val grass: GrassParams = GrassParams(),
    /** `MESH` only: up to [MAX_LODS], finest first. */
    val lods: List<FoliageLod> = emptyList(),
    /** Optional far LOD (§4.3, later slice); blank = the last mesh LOD down to [cullScreenSize]. */
    val impostor: String = "",
    /** Below this projected height (fraction of the viewport), nothing is drawn. */
    val cullScreenSize: Float = 0.01f,
    val wind: FoliageWind = FoliageWind(),
    /** Null: grass never casts, meshes do. LODs ≥ 2 never cast. */
    val castShadows: Boolean? = null,
    val collider: FoliageCollider = FoliageCollider(),
    /** Optional `.skmat` for every part (e.g. a tinted leaf material); blank = the model's own materials. */
    val material: String = "",
    /** Per-instance brightness and hue jitter, 0..1 (seeded per instance). */
    val tintVariation: Float = 0.15f,
) {
    /** Whether instances of this type cast shadows. */
    val casts: Boolean get() = castShadows ?: (kind == FoliageKind.MESH)

    /** The mesh LODs actually used (at most [MAX_LODS], with a model). */
    fun effectiveLods(): List<FoliageLod> = lods.filter { it.model.isNotBlank() }.take(MAX_LODS)

    fun toJson(): String = engineJson.encodeToString(serializer(), this)

    companion object {
        const val CURRENT_VERSION = 1
        const val EXTENSION = "skfoliage"
        const val MAX_LODS = 3

        /** Built-in grass, used by a layer with no type and as the default layer of a new foliage patch. */
        const val DEFAULT_GRASS_ID = "engine:foliage/grass"
        val DEFAULT_GRASS = FoliageType()

        fun fromJson(text: String): FoliageType {
            val type = engineJson.decodeFromString(serializer(), text)
            require(type.version <= CURRENT_VERSION) { "Foliage version ${type.version} is newer than supported $CURRENT_VERSION" }
            return type
        }
    }
}
