package com.pafoid.skate.engine.assets.data.models

import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import org.joml.Matrix4f

data class MeshPart(
    var vaoId: Int = -1,
    var vertexCount: Int = 0,
    val vertices: FloatArray = floatArrayOf(),
    val texCoords: FloatArray = floatArrayOf(),
    val texCoords1: FloatArray = floatArrayOf(),
    val normals: FloatArray = floatArrayOf(),
    val tangents: FloatArray = floatArrayOf(),
    val colors: FloatArray = floatArrayOf(),
    val joints: IntArray = intArrayOf(),
    val weights: FloatArray = floatArrayOf(),
    val indices: IntArray = intArrayOf(),
    val material: Material = Material(),
    var inverseBindMatrices: List<Matrix4f> = emptyList(),
    val enabledAttributes: MutableList<Int> = mutableListOf(0, 1, 2),
    /** Null until uploaded. */
    val input: RhiVertexInput? = null,
    /** For hiding or overriding parts by name; empty when unnamed. */
    var name: String = "",
) {
    /** Counts the changes made to the vertices in place, so cached shadow layers draw the part again. */
    var revision: Int = 0

    /** The mesh models its back faces too: they are culled even when the material is double-sided. */
    var backFaces: Boolean = false

    /** Whether a bone moves any vertex: imported meshes without bones have [joints] too, with [weights] all 0. */
    val isSkinned: Boolean by lazy(LazyThreadSafetyMode.PUBLICATION) { joints.isNotEmpty() && weights.any { it > 0f } }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as MeshPart

        if (!vertices.contentEquals(other.vertices)) return false
        if (!texCoords.contentEquals(other.texCoords)) return false
        if (!texCoords1.contentEquals(other.texCoords1)) return false
        if (!normals.contentEquals(other.normals)) return false
        if (!tangents.contentEquals(other.tangents)) return false
        if (!colors.contentEquals(other.colors)) return false
        if (!joints.contentEquals(other.joints)) return false
        if (!weights.contentEquals(other.weights)) return false
        if (!indices.contentEquals(other.indices)) return false
        if (material != other.material) return false
        if (name != other.name) return false
        if (vaoId != other.vaoId) return false
        if (vertexCount != other.vertexCount) return false
        if (inverseBindMatrices != other.inverseBindMatrices) return false

        return true
    }

    override fun hashCode(): Int {
        var result = 0
        result = 31 * result + vaoId.hashCode()
        result = 31 * result + vertexCount.hashCode()
        result = 31 * result + vertices.contentHashCode()
        result = 31 * result + vertices.contentHashCode()
        result = 31 * result + texCoords.contentHashCode()
        result = 31 * result + texCoords1.contentHashCode()
        result = 31 * result + normals.contentHashCode()
        result = 31 * result + tangents.contentHashCode()
        result = 31 * result + colors.contentHashCode()
        result = 31 * result + joints.contentHashCode()
        result = 31 * result + weights.contentHashCode()
        result = 31 * result + indices.contentHashCode()
        result = 31 * result + material.hashCode()
        result = 31 * result + inverseBindMatrices.hashCode()
        result = 31 * result + name.hashCode()
        return result
    }
}