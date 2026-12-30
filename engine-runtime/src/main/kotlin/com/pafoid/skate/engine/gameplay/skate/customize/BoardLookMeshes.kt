package com.pafoid.skate.engine.gameplay.skate.customize

import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.procedural.MeshBuilder
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateboardShape
import com.pafoid.skate.engine.render.RuntimeMeshPool
import com.pafoid.skate.engine.render.material.Srgb
import com.pafoid.skate.engine.render.rhi.RhiContext
import org.joml.Vector3f
import org.joml.Vector4f

/** The triangle arrays of a [MeshBuilder]: positions, normals and UVs per vertex, counter-clockwise triangles. */
class MeshArrays(val positions: FloatArray, val normals: FloatArray, val uvs: FloatArray, val indices: IntArray) {
    companion object {
        /** Read back from [MeshBuilder.toObj], its only public form of the vertex data. */
        fun of(mesh: MeshBuilder): MeshArrays {
            val positions = ArrayList<Float>()
            val normals = ArrayList<Float>()
            val uvs = ArrayList<Float>()
            val indices = ArrayList<Int>()
            mesh.toObj("part").lineSequence().forEach { line ->
                val fields = line.trim().split(' ')
                when (fields[0]) {
                    "v" -> fields.subList(1, 4).mapTo(positions) { it.toFloat() }
                    "vn" -> fields.subList(1, 4).mapTo(normals) { it.toFloat() }
                    "vt" -> fields.subList(1, 3).mapTo(uvs) { it.toFloat() }
                    "f" -> fields.drop(1).mapTo(indices) { it.substringBefore('/').toInt() - 1 }
                }
            }
            return MeshArrays(
                positions.toFloatArray(), normals.toFloatArray(), uvs.toFloatArray(), indices.toIntArray(),
            )
        }
    }
}

/** Behind an interface so tests and headless runs need no GPU. */
interface BoardLookMeshes {
    fun upload(mesh: MeshArrays, material: Material): MeshPart

    fun release(part: MeshPart)

    companion object {
        /** The parts keep their arrays only: nothing draws without a GPU. */
        val CPU_ONLY: BoardLookMeshes = object : BoardLookMeshes {
            override fun upload(mesh: MeshArrays, material: Material) = MeshPart(
                vertexCount = mesh.indices.size, vertices = mesh.positions, normals = mesh.normals,
                texCoords = mesh.uvs, indices = mesh.indices, material = material,
            )

            override fun release(part: MeshPart) = Unit
        }

        /** The runtime mesh pool when this thread has a GPU device, else [CPU_ONLY]. */
        val POOL: BoardLookMeshes = object : BoardLookMeshes {
            override fun upload(mesh: MeshArrays, material: Material): MeshPart = if (RhiContext.device == null) {
                CPU_ONLY.upload(mesh, material)
            } else {
                RuntimeMeshPool.shared.upload(mesh.positions, mesh.normals, mesh.uvs, mesh.indices, material)
            }

            override fun release(part: MeshPart) = RuntimeMeshPool.shared.release(part)
        }
    }
}

/** Names and colours of the board look's materials, one per [SkateboardShape.Part]. */
object BoardLookMaterials {
    fun nameOf(part: SkateboardShape.Part): String = "skateboard." + part.name.lowercase()

    /** [linear] is linear RGB like the board's vertex colours; materials hold sRGB. */
    fun of(part: SkateboardShape.Part, linear: Vector3f = part.color): Material = Material(
        baseColor = Vector4f(Srgb.toSrgb(linear.x), Srgb.toSrgb(linear.y), Srgb.toSrgb(linear.z), 1f),
        name = nameOf(part),
    )
}
