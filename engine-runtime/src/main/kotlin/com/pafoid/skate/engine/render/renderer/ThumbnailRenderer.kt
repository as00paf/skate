package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.render.terrain.SurfaceDebugView
import com.pafoid.skate.engine.utils.ShaderConst
import java.nio.ByteBuffer

private const val THUMBNAIL_SIZE = 256

private val CLEAR = ClearValues(floatArrayOf(0.5f, 0.5f, 0.5f, 1f), 1f)

/** Each [renderThumbnail] returns a NEW texture; the caller caches and closes it. */
class ThumbnailRenderer(
    private val assetsManager: AssetsManager,
    private val modelRenderer: ModelRenderer,
) {
    private var shader: Shader = assetsManager.getShader(Assets.Shaders.SHADER_3D_DEFAULT)
    private var fbo: FrameBuffer = FrameBuffer(THUMBNAIL_SIZE, THUMBNAIL_SIZE)

    private val transform = Transform()

    init {
        fbo.initialize()
    }

    fun renderThumbnail(model: `3dModel`): RhiTexture = textureFromPixels(renderPixels(model))

    /**
     * RGBA8 rows bottom-up, [SIZE]×[SIZE]: the framebuffer as read back. Starts from a clean slate like a frame does:
     * the editor UI may call it after ImGui drew. The program is shared with the geometry pass, so [StudioLighting]
     * replaces what the last scene frame left in it.
     */
    fun renderPixels(model: `3dModel`): ByteBuffer {
        val device = RhiContext.require()
        device.beginFrame()
        val cmd = device.commandList()
        cmd.beginPass(fbo.target, clear = CLEAR)

        val camera = ThumbnailCamera.framing(model.mesh.map { it.vertices })

        transform.translation.set(0f, 0f, 0f)
        transform.setEulerDegrees(0f, 0f, 0f)
        transform.scale.set(1f, 1f, 1f)

        shader.uploadMat4f(ShaderConst.Uniforms.PROJECTION_MATRIX, camera.projection)
        shader.uploadMat4f(ShaderConst.Uniforms.VIEW_MATRIX, camera.view)
        shader.uploadMat4f(ShaderConst.Uniforms.TRANSFORMATION_MATRIX, transform.worldMatrix)

        StudioLighting.upload(shader)

        SurfaceDebugView.hidden {
            modelRenderer.render(
                transform = transform,
                renderComponent = RenderComponent(model = model, castShadow = false, receiveShadow = false),
                shader = shader,
                cameraPosition = camera.eye,
            )
        }
        cmd.endPass()

        return readFbo(device, fbo)
    }

    /** Synchronous readback. */
    private fun readFbo(device: RhiDevice, fbo: FrameBuffer): ByteBuffer {
        val pixelBuffer = ByteBuffer.allocateDirect(THUMBNAIL_SIZE * THUMBNAIL_SIZE * 4)
        device.readPixels(fbo.target, 0, IntRect(0, 0, THUMBNAIL_SIZE, THUMBNAIL_SIZE), PixelFormat.RGBA8, pixelBuffer)
        pixelBuffer.rewind()
        return pixelBuffer
    }

    /** Bottom-up rows, as [renderPixels] returns them. */
    private fun textureFromPixels(pixelBuffer: ByteBuffer): RhiTexture {
        val device = RhiContext.require()
        val texture = device.createTexture(TextureDesc(
            TextureType.TEXTURE_2D, PixelFormat.RGBA8, THUMBNAIL_SIZE, THUMBNAIL_SIZE,
            sampler = SamplerDesc(minFilter = Filter.LINEAR, magFilter = Filter.LINEAR, wrap = Wrap.CLAMP_TO_EDGE),
        ))
        texture.upload(0, 0, pixelBuffer)
        return texture
    }

    companion object {
        const val SIZE = THUMBNAIL_SIZE
    }

    /** Thumbnail textures are owned and deleted by ThumbnailCache. */
    fun destroy() {
        fbo.destroy()
    }
}
