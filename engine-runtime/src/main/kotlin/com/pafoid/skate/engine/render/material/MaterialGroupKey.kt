package com.pafoid.skate.engine.render.material

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material

/**
 * A model, the values of its material override and a texture scale, compared by value except the model and textures
 * (by identity). It copies the material's values instead of keeping the material, so editing a material later never
 * changes a key already in a map. Without an override the model's own part materials apply, so the model decides.
 */
class MaterialGroupKey {
    private var model: `3dModel`? = null
    private var overridden = false
    private val textures = arrayOfNulls<Texture>(TEXTURES)
    private val values = FloatArray(VALUES)
    private var doubleSided = false
    private var alphaMode = AlphaMode.OPAQUE
    private var shader: String? = null
    private var surface = ""
    private var hash = 0

    fun set(model: `3dModel`, material: Material?, textureScale: Float): MaterialGroupKey {
        this.model = model
        overridden = material != null
        values.fill(0f)
        textures.fill(null)
        doubleSided = false
        alphaMode = AlphaMode.OPAQUE
        shader = null
        surface = ""
        values[0] = textureScale
        if (material != null) {
            textures[0] = material.baseColorTexture
            textures[1] = material.normalMap
            textures[2] = material.metallicRoughnessTexture
            textures[3] = material.aoTexture
            textures[4] = material.emissiveTexture
            val c = material.baseColor
            values[1] = c.x; values[2] = c.y; values[3] = c.z; values[4] = c.w
            values[5] = material.baseColorFactor
            values[6] = material.metallicFactor
            values[7] = material.roughnessFactor
            val e = material.emissiveFactor
            values[8] = e.x; values[9] = e.y; values[10] = e.z
            values[11] = material.alphaCutoff
            doubleSided = material.doubleSided
            alphaMode = material.alphaMode
            shader = material.shader
            surface = material.surface
        }
        var h = System.identityHashCode(model)
        h = 31 * h + overridden.hashCode()
        for (t in textures) h = 31 * h + System.identityHashCode(t)
        for (v in values) h = 31 * h + v.toRawBits()
        h = 31 * h + doubleSided.hashCode()
        h = 31 * h + alphaMode.ordinal
        h = 31 * h + (shader?.hashCode() ?: 0)
        h = 31 * h + surface.hashCode()
        hash = h
        return this
    }

    fun copy(): MaterialGroupKey {
        val k = MaterialGroupKey()
        k.model = model
        k.overridden = overridden
        textures.copyInto(k.textures)
        values.copyInto(k.values)
        k.doubleSided = doubleSided
        k.alphaMode = alphaMode
        k.shader = shader
        k.surface = surface
        k.hash = hash
        return k
    }

    override fun hashCode(): Int = hash

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MaterialGroupKey) return false
        if (hash != other.hash || model !== other.model || overridden != other.overridden) return false
        for (i in textures.indices) if (textures[i] !== other.textures[i]) return false
        for (i in values.indices) if (values[i].toRawBits() != other.values[i].toRawBits()) return false
        val flags = doubleSided == other.doubleSided && alphaMode == other.alphaMode
        return flags && shader == other.shader && surface == other.surface
    }
}

private const val TEXTURES = 5
private const val VALUES = 12
