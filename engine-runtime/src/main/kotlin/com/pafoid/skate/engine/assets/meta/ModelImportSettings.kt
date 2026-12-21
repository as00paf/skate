package com.pafoid.skate.engine.assets.meta

import org.joml.Matrix4f
import java.io.File

/** The engine is Y up; Blender and many CAD tools export Z up. */
enum class ModelUpAxis { Y_UP, Z_UP }

enum class ModelCollision { NONE, BOX, CONVEX, MESH }

/**
 * Stored as `model.*` keys in the `.meta` sidecar (no schema change). [scale] and [upAxis] are baked into the meshes
 * and skeleton root on build, so a reimport applies them.
 */
data class ModelImportSettings(
    /** For example 0.01 for a centimetre export. */
    val scale: Float = 1f,
    val upAxis: ModelUpAxis = ModelUpAxis.Y_UP,
    val collision: ModelCollision = ModelCollision.NONE,
    val extractMaterials: Boolean = false,
) {
    /** The up-axis rotation, then [scale]. */
    fun rootTransform(): Matrix4f {
        val m = Matrix4f().scale(scale)
        if (upAxis == ModelUpAxis.Z_UP) m.rotateX(-Math.PI.toFloat() / 2f)
        return m
    }

    fun toSettings(): Map<String, String> = mapOf(
        SCALE to scale.toString(),
        UP_AXIS to upAxis.name,
        COLLISION to collision.name,
        EXTRACT_MATERIALS to extractMaterials.toString(),
    )

    /** Only what changes the cooked `.skmodel`: [scale] and [upAxis] are baked in; [collision] and the rest are not. */
    fun cookingSettings(): Map<String, String> = mapOf(SCALE to scale.toString(), UP_AXIS to upAxis.name)

    fun applyTo(meta: AssetMeta): AssetMeta = meta.copy(settings = meta.settings + toSettings())

    companion object {
        const val SCALE = "model.scale"
        const val UP_AXIS = "model.upAxis"
        const val COLLISION = "model.collision"
        const val EXTRACT_MATERIALS = "model.extractMaterials"

        val EXTENSIONS = setOf("glb", "gltf", "obj", "fbx", "dae")

        fun isModel(file: File): Boolean = file.extension.lowercase() in EXTENSIONS

        /** Missing, unreadable or non-positive values fall back to the defaults. */
        fun from(settings: Map<String, String>) = ModelImportSettings(
            scale = settings[SCALE]?.toFloatOrNull()?.takeIf { it > 0f && it.isFinite() } ?: 1f,
            upAxis = enumOf<ModelUpAxis>(settings[UP_AXIS]) ?: ModelUpAxis.Y_UP,
            collision = enumOf<ModelCollision>(settings[COLLISION]) ?: ModelCollision.NONE,
            extractMaterials = settings[EXTRACT_MATERIALS]?.toBooleanStrictOrNull() ?: false,
        )

        fun read(model: File): ModelImportSettings = from(AssetMeta.read(model)?.settings.orEmpty())

        /** The defaults for in-memory or packed models without a file. */
        fun forPath(path: String?): ModelImportSettings =
            if (path.isNullOrBlank() || path.startsWith("*")) ModelImportSettings() else read(File(path))

        private inline fun <reified E : Enum<E>> enumOf(value: String?): E? =
            value?.let { v -> enumValues<E>().firstOrNull { it.name.equals(v, ignoreCase = true) } }
    }
}
