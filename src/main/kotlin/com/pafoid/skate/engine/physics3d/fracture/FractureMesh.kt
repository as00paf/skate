package com.pafoid.skate.engine.physics3d.fracture

/**
 * A triangle mesh for runtime fracture (PHY-29 §6.4): the input render mesh on the CPU, and each piece's mesh. All in
 * the prop's frame. Vertices carry a position, a normal and a UV; each triangle a material slot.
 */
class FractureMesh(
    /** x, y, z per vertex. */
    val positions: FloatArray,
    /** x, y, z per vertex. */
    val normals: FloatArray,
    /** u, v per vertex. */
    val uvs: FloatArray,
    /** Three vertex indices per triangle, counter-clockwise seen from outside. */
    val indices: IntArray,
    /** Material slot per triangle. */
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

    /** True when every array matches [other]'s bit for bit (determinism checks). */
    fun contentEquals(other: FractureMesh): Boolean =
        positions.contentEquals(other.positions) && normals.contentEquals(other.normals) && uvs.contentEquals(other.uvs) &&
            indices.contentEquals(other.indices) && materials.contentEquals(other.materials)
}
