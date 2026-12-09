package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.data.models.AlphaMode
import org.joml.Matrix4f
import org.joml.Vector4f

/**
 * A model as the importer leaves it, before any GPU upload (AST-72, TLG-12 §6 slice 7): what Assimp reads in the editor
 * and what a cooked `.skmodel` holds in an exported game. [ModelBuilder] turns either into a `3dModel` the same way.
 */
class ModelData(
    val parts: List<PartData>,
    val skeleton: BoneData?,
    val boneCount: Int,
    /** Encoded images embedded in the model file, by index (material references `*<index>`). */
    val embedded: Map<Int, ByteArray>,
)

/** One mesh: vertex attributes already in model space (import transform applied), normals regenerated when empty. */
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

/** The material values read from the model file. Texture references are as written in it: a path or `*<index>`. */
class MaterialData(
    val name: String = "",
    val baseColor: Vector4f = Vector4f(1f),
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

/** A skeleton node: [index] -1 for a node that only groups bones. */
class BoneData(
    val index: Int,
    val name: String,
    val bindLocal: Matrix4f,
    val inverseBind: Matrix4f,
    val children: List<BoneData>,
)
