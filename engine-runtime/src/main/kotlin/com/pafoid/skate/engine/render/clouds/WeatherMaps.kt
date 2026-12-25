package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.Wrap

/** The project's own weather map for [clouds], made to tile; null when it has none. */
internal fun weatherOf(clouds: CloudLayerComponent, load: (String) -> RhiTexture?): RhiTexture? {
    val texture = clouds.weatherMap.takeIf { it.isNotBlank() }?.let(load)
    if (texture != null && (texture.sampler.wrap != Wrap.REPEAT || texture.sampler.wrapV != Wrap.REPEAT)) {
        texture.setSampler(texture.sampler.copy(wrap = Wrap.REPEAT, wrapV = Wrap.REPEAT))
    }
    return texture
}
