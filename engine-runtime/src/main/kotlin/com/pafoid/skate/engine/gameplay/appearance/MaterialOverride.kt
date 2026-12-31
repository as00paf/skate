package com.pafoid.skate.engine.gameplay.appearance

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.serialization.Vector4fSerializer
import kotlinx.serialization.Serializable
import org.joml.Vector4f

/** Applied by material name to a worn item's model or the body. Null fields keep the material's own value. */
@Serializable
data class MaterialOverride(
    /** RGBA, 0 to 1. */
    val baseColor: @Serializable(with = Vector4fSerializer::class) Vector4f? = null,
    val baseColorTexture: String? = null,
    val roughness: Float? = null,
    val metallic: Float? = null,
) {
    /** Never [base] itself, which the model shares with every user. A texture that does not load keeps [base]'s. */
    fun applyTo(base: Material, loadTexture: (String) -> Texture?): Material = base.copy(
        baseColor = Vector4f(baseColor ?: base.baseColor),
        baseColorTexture = baseColorTexture?.takeIf { it.isNotBlank() }?.let { runCatching { loadTexture(it) }.getOrNull() } ?: base.baseColorTexture,
        roughnessFactor = roughness ?: base.roughnessFactor,
        metallicFactor = metallic ?: base.metallicFactor,
        emissiveFactor = org.joml.Vector3f(base.emissiveFactor),
    )

    companion object {
        /** A material whose name ends so has one plain colour that is there to be changed. */
        const val ACCENT_SUFFIX = "_accent"

        /** Multiplied into the base colour; the colour of an accent material ([ACCENT_SUFFIX]) is replaced. */
        fun tinted(base: Material, tint: Vector4f): Material = base.copy(
            baseColor = if (base.name.endsWith(ACCENT_SUFFIX)) Vector4f(tint) else Vector4f(base.baseColor).mul(tint),
            emissiveFactor = org.joml.Vector3f(base.emissiveFactor),
        )
    }
}
