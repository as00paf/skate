package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiTexture

/**
 * The textures `cloud_density.glsl` cuts the clouds from; the flat layer needs no [detail]. [fade]: see
 * [SeededTextures].
 */
internal class CloudMarchMaps(
    private val weather: RhiTexture,
    private val shape: RhiTexture,
    private val detail: RhiTexture?,
    val fade: Float,
) {
    /** On units 0 to [UNITS] - 1. [program] must be bound. */
    fun bind(program: Shader, cmd: RhiCommandList) {
        program.uploadInt(WEATHER, 0)
        program.uploadInt(SHAPE, 1)
        cmd.setTexture(0, weather)
        cmd.setTexture(1, shape)
        if (detail == null) return
        program.uploadInt(DETAIL, 2)
        cmd.setTexture(2, detail)
    }

    companion object {
        const val UNITS = 3
    }
}

private const val WEATHER = "uWeather"
private const val SHAPE = "uShape"
private const val DETAIL = "uDetail"
