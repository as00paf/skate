package com.pafoid.skate.engine.render.material

import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import com.pafoid.skate.engine.utils.TextureSlots
import kotlinx.serialization.Serializable

@Serializable
enum class ParamType(val components: Int) { FLOAT(1), VEC2(2), VEC3(3), VEC4(4), INT(1), BOOL(1) }

/**
 * [srgbColor]: an authored colour (sRGB, as a colour picker shows it), uploaded converted to linear; alpha stays as
 * is.
 */
@Serializable
data class MaterialParamDef(
    val name: String,
    val type: ParamType,
    val uniform: String,
    val default: List<Float>,
    val srgbColor: Boolean = false,
) {
    init {
        require(default.size == type.components) { "Param '$name' default needs ${type.components} values" }
        require(!srgbColor || type == ParamType.VEC3 || type == ParamType.VEC4) {
            "Colour param '$name' must be a VEC3 or VEC4"
        }
    }
}

/**
 * [srgbUniform]: a colour slot. The shader decodes its texture from sRGB unless this bool says the texture has an sRGB
 * format, which the GPU already decodes. Data slots (normal, roughness, masks) have none and stay linear.
 */
@Serializable
data class TextureSlotDef(
    val name: String,
    val slot: Int,
    val samplerUniform: String,
    val hasUniform: String? = null,
    val srgbUniform: String? = null,
)

@Serializable
data class MaterialSchema(
    val id: String,
    val shader: String,
    val params: List<MaterialParamDef>,
    val textures: List<TextureSlotDef>,
) {
    val floatCount: Int = params.sumOf { it.type.components }
    fun param(name: String): MaterialParamDef? = params.firstOrNull { it.name == name }

    companion object {
        const val PBR_ID = "pbr-metallic-roughness"

        object Param {
            const val BASE_COLOR = "baseColor"
            const val BASE_COLOR_FACTOR = "baseColorFactor"
            const val METALLIC_FACTOR = "metallicFactor"
            const val ROUGHNESS_FACTOR = "roughnessFactor"
            const val EMISSIVE_FACTOR = "emissiveFactor"
            const val ALPHA_MODE = "alphaMode"
            const val ALPHA_CUTOFF = "alphaCutoff"
            const val TRANSMISSION = "transmission"
        }

        object Tex {
            const val BASE_COLOR = "baseColor"
            const val NORMAL = "normal"
            const val METALLIC_ROUGHNESS = "metallicRoughness"
            const val AO = "ao"
            const val EMISSIVE = "emissive"
        }

        /** Slot numbers and uniform names match the 3D shader. */
        val PBR = MaterialSchema(
            id = PBR_ID,
            shader = "default3d",
            params = listOf(
                MaterialParamDef(Param.BASE_COLOR, ParamType.VEC4, Uniforms.BASE_COLOR, listOf(1f, 1f, 1f, 1f),
                    srgbColor = true),
                MaterialParamDef(Param.BASE_COLOR_FACTOR, ParamType.FLOAT, Uniforms.BASE_COLOR_FACTOR, listOf(1f)),
                MaterialParamDef(Param.METALLIC_FACTOR, ParamType.FLOAT, Uniforms.METALLIC_FACTOR, listOf(0f)),
                MaterialParamDef(Param.ROUGHNESS_FACTOR, ParamType.FLOAT, Uniforms.ROUGHNESS_FACTOR, listOf(0.5f)),
                MaterialParamDef(Param.EMISSIVE_FACTOR, ParamType.VEC3, Uniforms.EMISSIVE_FACTOR, listOf(0f, 0f, 0f),
                    srgbColor = true),
                MaterialParamDef(Param.ALPHA_MODE, ParamType.INT, Uniforms.ALPHA_MODE, listOf(0f)),
                MaterialParamDef(Param.ALPHA_CUTOFF, ParamType.FLOAT, Uniforms.ALPHA_CUTOFF, listOf(0.5f)),
                MaterialParamDef(Param.TRANSMISSION, ParamType.FLOAT, Uniforms.TRANSMISSION, listOf(0f)),
            ),
            textures = listOf(
                TextureSlotDef(Tex.BASE_COLOR, TextureSlots.BASE_COLOR, Uniforms.BASE_COLOR_TEXTURE,
                    Uniforms.HAS_BASE_COLOR_TEXTURE, Uniforms.BASE_COLOR_TEXTURE_SRGB),
                TextureSlotDef(Tex.NORMAL, TextureSlots.NORMAL, Uniforms.NORMAL_MAP, Uniforms.HAS_NORMAL_MAP),
                TextureSlotDef(Tex.METALLIC_ROUGHNESS, TextureSlots.METALLIC_ROUGHNESS, Uniforms.METALLIC_ROUGHNESS_TEXTURE, Uniforms.HAS_METALLIC_ROUGHNESS_TEXTURE),
                TextureSlotDef(Tex.AO, TextureSlots.AO, Uniforms.AO_TEXTURE, Uniforms.HAS_AO_TEXTURE),
                TextureSlotDef(Tex.EMISSIVE, TextureSlots.EMISSIVE, Uniforms.EMISSIVE_TEXTURE,
                    Uniforms.HAS_EMISSIVE_TEXTURE, Uniforms.EMISSIVE_TEXTURE_SRGB),
            ),
        )
    }
}

object MaterialSchemas {
    private val schemas = HashMap<String, MaterialSchema>().apply { put(MaterialSchema.PBR_ID, MaterialSchema.PBR) }

    fun register(schema: MaterialSchema) { schemas[schema.id] = schema }
    fun get(id: String): MaterialSchema? = schemas[id]
    fun require(id: String): MaterialSchema = get(id) ?: throw IllegalArgumentException("Unknown material schema '$id'")
}
