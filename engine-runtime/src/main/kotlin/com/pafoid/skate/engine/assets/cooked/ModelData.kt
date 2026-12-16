package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.data.models.AlphaMode
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f

/** A model before any GPU upload: what Assimp reads in the editor and what a cooked `.skmodel` holds. */
class ModelData(
    val parts: List<PartData>,
    val skeleton: BoneData?,
    val boneCount: Int,
    /** Material references are `*<index>`. */
    val embedded: Map<Int, ByteArray>,
)

/** Attributes are in model space (import transform applied); empty normals are regenerated. */
class PartData(
    val name: String,
    val positions: FloatArray,
    val texCoords: FloatArray,
    val texCoords1: FloatArray,
    val normals: FloatArray,
    val tangents: FloatArray,
    val colors: FloatArray,
    val joints: IntArray,
    val weights: FloatArray,
    val indices: IntArray,
    val material: MaterialData,
)

/** Texture references are as written in the file: a path or `*<index>`. */
class MaterialData(
    val name: String = "",
    val baseColor: Vector4f = Vector4f(1f),
    val emissive: Vector3f = Vector3f(0f),
    val doubleSided: Boolean = false,
    val alphaMode: AlphaMode = AlphaMode.OPAQUE,
    val alphaCutoff: Float = 0.5f,
    val baseColorTexture: String? = null,
    val normalMap: String? = null,
    val metallicRoughnessTexture: String? = null,
    val aoTexture: String? = null,
    val emissiveTexture: String? = null,
) {
    val textures: List<String> get() = listOfNotNull(baseColorTexture, normalMap, metallicRoughnessTexture, aoTexture, emissiveTexture)
}

/** [index] -1 for a node that only groups bones. */
class BoneData(
    val index: Int,
    val name: String,
    val bindLocal: Matrix4f,
    val inverseBind: Matrix4f,
    val children: List<BoneData>,
)
