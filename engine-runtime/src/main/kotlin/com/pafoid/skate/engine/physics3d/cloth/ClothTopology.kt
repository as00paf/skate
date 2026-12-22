package com.pafoid.skate.engine.physics3d.cloth

/** Distance constraints: two particle indices each in [indices], with their rest length and XPBD compliance. */
class ClothEdges(val indices: IntArray, val restLength: FloatArray, val compliance: FloatArray) {
    val count: Int get() = restLength.size

    init {
        require(indices.size == count * 2 && compliance.size == count) { "indices, restLength and compliance disagree" }
    }
}

/**
 * Particles, distance constraints and aero triangles of a cloth; [ClothSolver] does not change it.
 * [rest] holds x, y, z per particle, [triangles] three particle indices per triangle. [around] is null for a cloth with
 * no inside; else four particles per particle: previous and next column, row above and row below.
 */
class ClothTopology(
    val rest: FloatArray,
    val pinned: BooleanArray,
    val maxDistance: FloatArray,
    val edges: ClothEdges,
    val triangles: IntArray,
    val around: IntArray? = null,
) {
    val particleCount: Int get() = pinned.size
    val triangleCount: Int get() = triangles.size / 3

    init {
        require(rest.size == particleCount * 3) { "rest needs 3 floats per particle" }
        require(maxDistance.size == particleCount) { "maxDistance needs one value per particle" }
        require(triangles.size % 3 == 0) { "triangles need 3 indices each" }
        require(around == null || around.size == particleCount * 4) { "around needs 4 particles per particle" }
    }
}
