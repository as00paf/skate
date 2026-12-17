package com.pafoid.skate.engine.render.rhi.glcommon

import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureType

/** The GL filter for an RHI filter; [compare] is whether the texture samples with depth compare. */
internal fun interface GlFilterMap {
    fun filter(filter: Filter, compare: Boolean): Int

    companion object {
        val PLAIN = GlFilterMap { filter, _ -> GlEnums.filter(filter) }
    }
}

/** Sampler parameters on the texture bound to [target]. */
internal object GlSampler {
    /**
     * Sets the parameters of [s] that differ from [previous] (all of them, except a default anisotropy, when null).
     * Filters are set again when compare turns on or off, since [filters] may depend on it.
     */
    @Suppress("LongParameterList") // the GL texture state a sampler change reads
    fun apply(
        api: GlApi,
        target: Int,
        type: TextureType,
        s: SamplerDesc,
        previous: SamplerDesc?,
        anisotropy: Boolean,
        filters: GlFilterMap = GlFilterMap.PLAIN,
    ) {
        applyWrapsAndFilters(api, target, type, s, previous, filters)
        if (anisotropy && (previous?.anisotropy ?: 1f) != s.anisotropy) {
            api.texParameterf(target, Gl.TEXTURE_MAX_ANISOTROPY, s.anisotropy)
        }
        if (previous?.compare != s.compare) {
            val func = s.compare
            if (func != null) {
                api.texParameteri(target, Gl.TEXTURE_COMPARE_MODE, Gl.COMPARE_REF_TO_TEXTURE)
                api.texParameteri(target, Gl.TEXTURE_COMPARE_FUNC, GlEnums.compare(func))
            } else if (previous != null) {
                api.texParameteri(target, Gl.TEXTURE_COMPARE_MODE, Gl.NONE)
            }
        }
    }

    @Suppress("LongParameterList") // the part of apply's state it reads
    private fun applyWrapsAndFilters(
        api: GlApi,
        target: Int,
        type: TextureType,
        s: SamplerDesc,
        previous: SamplerDesc?,
        filters: GlFilterMap,
    ) {
        val compare = s.compare != null
        if (previous?.wrap != s.wrap) {
            val wrap = GlEnums.wrap(s.wrap)
            api.texParameteri(target, Gl.TEXTURE_WRAP_S, wrap)
            if (type != TextureType.TEXTURE_2D) api.texParameteri(target, Gl.TEXTURE_WRAP_R, wrap)
        }
        if (previous?.wrapV != s.wrapV) api.texParameteri(target, Gl.TEXTURE_WRAP_T, GlEnums.wrap(s.wrapV))
        val compareChanged = previous != null && (previous.compare != null) != compare
        if (previous?.minFilter != s.minFilter || compareChanged) {
            api.texParameteri(target, Gl.TEXTURE_MIN_FILTER, filters.filter(s.minFilter, compare))
        }
        if (previous?.magFilter != s.magFilter || compareChanged) {
            api.texParameteri(target, Gl.TEXTURE_MAG_FILTER, filters.filter(s.magFilter, compare))
        }
    }
}
