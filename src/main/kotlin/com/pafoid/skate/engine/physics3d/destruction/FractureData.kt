package com.pafoid.skate.engine.physics3d.destruction

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector3f

/**
 * The contents of a `.skfracture` asset (PHY-29 §6.1, slice 29b): how a model breaks into pieces. A sidecar of the
 * fractured model, one mesh part per piece. Hulls, centres and volumes are precomputed so a break never builds a hull.
 * All positions are in the model's frame.
 */
@Serializable
data class FractureData(
    /** Format version; readers reject a newer one. */
    val version: Int = VERSION,
    /** GUID (or path) of the fractured model. */
    val model: String = "",
    /** Material of the cut faces, by material name; empty when the pieces have none of their own. */
    val interiorMaterial: String = "",
    val pieces: List<FracturePiece> = emptyList(),
) {
    /** Sum of the pieces' volumes, in cubic metres. */
    val totalVolume: Float get() = pieces.sumOf { it.volume.toDouble() }.toFloat()

    /** [piece]'s share of a prop of [propMass] kilograms: its volume share; an equal share when no piece has volume. */
    fun massOf(piece: FracturePiece, propMass: Float): Float {
        val total = totalVolume
        return if (total > 0f) propMass * piece.volume / total else propMass / pieces.size.coerceAtLeast(1)
    }

    companion object {
        const val VERSION = 1

        /** File extension of the asset. */
        const val EXTENSION = "skfracture"
    }
}

/** One piece of a [FractureData]. */
@Serializable
data class FracturePiece(
    /** Name of the model's mesh part that draws this piece (`MeshPart.name`). */
    val meshPart: String,
    /** Index of that part in the model, for models whose parts have no names. */
    val partIndex: Int,
    /** Convex hull points of the piece (at most [MAX_HULL_POINTS]), the piece's collider. */
    val hull: List<@Contextual Vector3f>,
    /** Centre of mass. */
    @Contextual val center: Vector3f,
    /** Cubic metres; the piece's mass is the prop's times its volume share. */
    val volume: Float,
    /** Stays static where it is when the prop breaks (a fence post's stump, a statue's base), the prop's remains. */
    val anchored: Boolean = false,
    /**
     * Never pooled, expired, culled or evicted (§7.2: a door that falls off, a puzzle piece); collides with characters.
     * Additive field: older readers ignore it. Not saved with the scene yet (§9, and per-part visibility, REN-32).
     */
    val persistent: Boolean = false,
) {
    companion object {
        /** Hull points kept per piece (§6.1). */
        const val MAX_HULL_POINTS = 64
    }
}
