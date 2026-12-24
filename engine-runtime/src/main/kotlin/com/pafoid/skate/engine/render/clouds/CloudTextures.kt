package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** The weather map, which every tier reads, and the flat layer's shape. */
class CloudTextures(
    scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
    device: () -> RhiDevice = RhiContext::require,
    nanoTime: () -> Long = System::nanoTime,
    fadeSeconds: Float = 1f,
    weatherSize: Int = CloudNoise.WEATHER_SIZE,
    detailSize: Int = CloudNoise.FLAT_DETAIL_SIZE,
) : SeededTextures(
    listOf(
        NoiseTexture(weatherSize, volume = false) { CloudNoise.weatherMap(it, weatherSize) },
        NoiseTexture(detailSize, volume = false) { CloudNoise.flatDetail(it, detailSize) },
    ),
    scope, device, nanoTime, fadeSeconds,
) {
    val weather: RhiTexture? get() = texture(0)
    val detail: RhiTexture? get() = texture(1)
}

/** The 3D noise the volumetric clouds are cut from. Needs `RhiCaps.texture3D`. */
class CloudVolumeTextures(
    scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
    device: () -> RhiDevice = RhiContext::require,
) : SeededTextures(
    listOf(
        NoiseTexture(CloudNoise.SHAPE_SIZE, volume = true) { CloudNoise.shape(it) },
        NoiseTexture(CloudNoise.DETAIL_SIZE, volume = true) { CloudNoise.detail(it) },
    ),
    scope, device,
) {
    val shape: RhiTexture? get() = texture(0)
    val detail: RhiTexture? get() = texture(1)
}
