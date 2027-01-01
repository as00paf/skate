package com.pafoid.skate.engine.render.cache

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.texture.TextureQualitySettings

class GpuMesh(val input: RhiVertexInput, val buffers: List<RhiBuffer>)

/** Key by a stable asset identity (path or GUID), so loading the same asset twice yields one GPU resource. */
class GpuResources(
    destroyShader: (Shader) -> Unit = { it.destroy() },
    destroyTexture: (Texture) -> Unit = { it.rhi?.let(TextureQualitySettings::close) },
    destroyMesh: (GpuMesh) -> Unit = { mesh ->
        mesh.input.close()
        mesh.buffers.forEach { it.close() }
    },
    maxIdle: Int = GpuResourceCache.DEFAULT_MAX_IDLE,
) {
    val shaders = GpuResourceCache<String, Shader>("shaders", destroyShader, maxIdle)
    val textures = GpuResourceCache<String, Texture>("textures", destroyTexture, maxIdle)
    val meshes = GpuResourceCache<String, GpuMesh>("meshes", destroyMesh, maxIdle)

    val totalCount: Int get() = shaders.size + textures.size + meshes.size

    fun disposeAll() {
        var failure: Throwable? = null
        for (action in listOf(meshes::disposeAll, textures::disposeAll, shaders::disposeAll)) {
            try {
                action()
            } catch (t: Throwable) {
                if (failure == null) failure = t else failure.addSuppressed(t)
            }
        }
        failure?.let { throw it }
    }
}
