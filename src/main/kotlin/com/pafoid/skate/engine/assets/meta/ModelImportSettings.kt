package com.pafoid.skate.engine.assets.meta

import org.joml.Matrix4f
import java.io.File

/** Which axis points up in the source file; the engine is Y up. Blender and many CAD tools export Z up. */
enum class ModelUpAxis { Y_UP, Z_UP }

/** The collider a placed model gets by default. */
enum class ModelCollision { NONE, BOX, CONVEX, MESH }

/**
 * Per-model import settings (AST-46, from the EDT-106 audit), stored as `model.*` keys in the file's `.meta` sidecar
 * (no `AssetMeta` schema change, like the texture settings). The defaults are what every model used before.
 * [scale] and [upAxis] are baked into the meshes and the skeleton root when the model is built, so a reimport applies
 * them; [collision] and [extractMaterials] are saved with the model and read by the code that places it.
 */
data class ModelImportSettings(
    /** Uniform scale applied to the whole model (for example 0.01 for a centimetre export). */
    val scale: Float = 1f,
    val upAxis: ModelUpAxis = ModelUpAxis.Y_UP,
    val collision: ModelCollision = ModelCollision.NONE,
    /** Write the model's materials out as editable material files instead of keeping them embedded. */
    val extractMaterials: Boolean = false,
) {
    /** The transform put above the scene root: the up-axis rotation, then [scale]. Identity for the defaults. */
    fun rootTransform(): Matrix4f {
        val m = Matrix4f().scale(scale)
        if (upAxis == ModelUpAxis.Z_UP) m.rotateX(-Math.PI.toFloat() / 2f)
        return m
    }

    /** The `model.*` sidecar keys (all of them, so the sidecar shows what is used). */
    fun toSettings(): Map<String, String> = mapOf(
        SCALE to scale.toString(),
        UP_AXIS to upAxis.name,
        COLLISION to collision.name,
        EXTRACT_MATERIALS to extractMaterials.toString(),
    )

    /** [meta] with these settings written over its model keys; the GUID and other keys are kept. */
    fun applyTo(meta: AssetMeta): AssetMeta = meta.copy(settings = meta.settings + toSettings())

    companion object {
        const val SCALE = "model.scale"
        const val UP_AXIS = "model.upAxis"
        const val COLLISION = "model.collision"
        const val EXTRACT_MATERIALS = "model.extractMaterials"

        /** Model files the Assimp loader reads. */
        val EXTENSIONS = setOf("glb", "gltf", "obj", "fbx", "dae")

        fun isModel(file: File): Boolean = file.extension.lowercase() in EXTENSIONS

        /** Missing, unreadable or non-positive values fall back to the defaults. */
        fun from(settings: Map<String, String>) = ModelImportSettings(
            scale = settings[SCALE]?.toFloatOrNull()?.takeIf { it > 0f && it.isFinite() } ?: 1f,
            upAxis = enumOf<ModelUpAxis>(settings[UP_AXIS]) ?: ModelUpAxis.Y_UP,
            collision = enumOf<ModelCollision>(settings[COLLISION]) ?: ModelCollision.NONE,
            extractMaterials = settings[EXTRACT_MATERIALS]?.toBooleanStrictOrNull() ?: false,
        )

        /** The settings in [model]'s sidecar; the defaults when it has none. */
        fun read(model: File): ModelImportSettings = from(AssetMeta.read(model)?.settings.orEmpty())

        /** [read] for a loaded path; the defaults for in-memory or packed models without a file. */
        fun forPath(path: String?): ModelImportSettings =
            if (path.isNullOrBlank() || path.startsWith("*")) ModelImportSettings() else read(File(path))

        private inline fun <reified E : Enum<E>> enumOf(value: String?): E? =
            value?.let { v -> enumValues<E>().firstOrNull { it.name.equals(v, ignoreCase = true) } }
    }
}
