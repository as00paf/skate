package com.pafoid.skate.engine.physics3d.fracture

/** All in the prop's frame; each triangle carries a material slot. */
class FractureMesh(
    /** x, y, z per vertex. */
    val positions: FloatArray,
    /** x, y, z per vertex. */
    val normals: FloatArray,
    /** u, v per vertex. */
    val uvs: FloatArray,
    /** Three vertex indices per triangle, counter-clockwise seen from outside. */
    val indices: IntArray,
    val materials: IntArray,
) {
    init {
        require(positions.size % 3 == 0 && normals.size == positions.size && uvs.size == positions.size / 3 * 2) {
            "positions, normals and uvs must describe the same vertices"
        }
        require(indices.size % 3 == 0 && materials.size == indices.size / 3) { "one material per triangle" }
    }

    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3
}
