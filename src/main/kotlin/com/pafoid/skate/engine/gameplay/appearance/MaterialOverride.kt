package com.pafoid.skate.engine.gameplay.appearance

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.serialization.Vector4fSerializer
import kotlinx.serialization.Serializable
import org.joml.Vector4f

/**
 * A change to one material, applied by material name to a worn item's model or to the body (GPL-24 §6.4): a shirt
 * colour, a tinted lens, a skin tone. Null fields keep the material's own value.
 */
@Serializable
data class MaterialOverride(
    /** Replaces the base colour (RGBA, 0 to 1). */
    val baseColor: @Serializable(with = Vector4fSerializer::class) Vector4f? = null,
    /** Project-relative or `engine:` texture replacing the base colour texture. */
    val baseColorTexture: String? = null,
    val roughness: Float? = null,
    val metallic: Float? = null,
) {
    /**
     * A copy of [base] with this override applied (never [base] itself, which the model shares with every user);
     * [loadTexture] resolves [baseColorTexture], and a texture that does not load keeps [base]'s.
     */
    fun applyTo(base: Material, loadTexture: (String) -> Texture?): Material = base.copy(
        baseColor = Vector4f(baseColor ?: base.baseColor),
        baseColorTexture = baseColorTexture?.takeIf { it.isNotBlank() }?.let { runCatching { loadTexture(it) }.getOrNull() } ?: base.baseColorTexture,
        roughnessFactor = roughness ?: base.roughnessFactor,
        metallicFactor = metallic ?: base.metallicFactor,
        emissiveFactor = org.joml.Vector3f(base.emissiveFactor),
    )

    companion object {
        /** [base] tinted by [tint] (multiplied into its base colour); a white tint is no change. */
        fun tinted(base: Material, tint: Vector4f): Material = base.copy(
            baseColor = Vector4f(base.baseColor).mul(tint),
            emissiveFactor = org.joml.Vector3f(base.emissiveFactor),
        )
    }
}
