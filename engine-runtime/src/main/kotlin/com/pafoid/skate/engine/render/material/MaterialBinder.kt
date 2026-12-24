package com.pafoid.skate.engine.render.material

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material

/**
 * Colour params ([MaterialParamDef.srgbColor]) are converted from sRGB to linear here, once per upload, and each colour
 * slot tells the shader whether its texture is already decoded by the GPU (an sRGB format). Skips parameter and
 * sampler uploads when the same sink already holds an identical snapshot, the common case after sorting. Assumes only
 * this binder writes material uniforms on a given shader.
 */
class MaterialBinder(
    private val schema: MaterialSchema = MaterialSchema.PBR,
    private val bindTexture: (slot: Int, texture: Texture) -> Unit,
) {
    private var current = Snapshot(schema)
    private var last = Snapshot(schema)
    private var lastSink: UniformSink? = null

    var uploadsSkipped = 0L
        private set
    var uploadsIssued = 0L
        private set

    private class Snapshot(schema: MaterialSchema) {
        val values = FloatArray(schema.floatCount)
        val textureIds = IntArray(schema.textures.size)
        val textureSrgb = BooleanArray(schema.textures.size)

        fun sameAs(o: Snapshot) =
            values.contentEquals(o.values) && textureIds.contentEquals(o.textureIds) &&
                textureSrgb.contentEquals(o.textureSrgb)
    }

    /**
     * A texture is present when it has a GPU texture: its native handle is not a usable flag (a Vulkan image handle
     * truncated to an Int can be negative).
     */
    private fun fill(material: Material, target: Snapshot) {
        var offset = 0
        for (p in schema.params) {
            material.readParam(p.name, target.values, offset)
            if (p.srgbColor) for (c in 0 until 3) target.values[offset + c] = Srgb.toLinear(target.values[offset + c])
            offset += p.type.components
        }
        for ((i, t) in schema.textures.withIndex()) {
            val texture = material.textureFor(t.name)
            target.textureIds[i] = texture?.let(::textureKey) ?: 0
            target.textureSrgb[i] = texture?.rhi?.desc?.format?.isSrgb == true
        }
    }

    private fun textureKey(texture: Texture): Int {
        val rhi = texture.rhi
        val key = if (rhi != null) System.identityHashCode(rhi) else texture.texId.takeIf { it > 0 } ?: return 0
        return if (key == 0) 1 else key
    }

    /** Texture units are shared across materials, so every texture is bound again; the binding cache skips repeats. */
    fun bind(material: Material, sink: UniformSink) {
        fill(material, current)
        for ((i, t) in schema.textures.withIndex()) {
            if (current.textureIds[i] != 0) material.textureFor(t.name)?.let { bindTexture(t.slot, it) }
        }
        if (lastSink === sink && current.sameAs(last)) {
            uploadsSkipped++
            return
        }
        upload(sink)
        uploadsIssued++
        val swap = last
        last = current
        current = swap
        lastSink = sink
    }

    private fun upload(sink: UniformSink) {
        val v = current.values
        var o = 0
        for (p in schema.params) {
            when (p.type) {
                ParamType.FLOAT -> sink.setFloat(p.uniform, v[o])
                ParamType.INT -> sink.setInt(p.uniform, v[o].toInt())
                ParamType.BOOL -> sink.setBool(p.uniform, v[o] != 0f)
                ParamType.VEC2 -> sink.setVec2(p.uniform, v[o], v[o + 1])
                ParamType.VEC3 -> sink.setVec3(p.uniform, v[o], v[o + 1], v[o + 2])
                ParamType.VEC4 -> sink.setVec4(p.uniform, v[o], v[o + 1], v[o + 2], v[o + 3])
            }
            o += p.type.components
        }
        for ((i, t) in schema.textures.withIndex()) {
            sink.setInt(t.samplerUniform, t.slot)
            t.hasUniform?.let { sink.setBool(it, current.textureIds[i] != 0) }
            t.srgbUniform?.let { sink.setBool(it, current.textureSrgb[i]) }
        }
    }

    fun invalidate() {
        lastSink = null
    }
}
