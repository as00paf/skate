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
import com.pafoid.skate.engine.utils.ShaderConst
import com.pafoid.skate.engine.utils.WORLD_UP
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Matrix4f
import org.joml.Vector3f
import java.nio.ByteBuffer
import kotlin.math.max

private const val THUMBNAIL_SIZE = 256

private val CLEAR = ClearValues(floatArrayOf(0.5f, 0.5f, 0.5f, 1f), 1f)

/** Each [renderThumbnail] returns a NEW texture; the caller caches and closes it. */
class ThumbnailRenderer(
    private val assetsManager: AssetsManager,
    private val modelRenderer: ModelRenderer,
) {
    private var shader: Shader = assetsManager.getShader(Assets.Shaders.SHADER_3D_DEFAULT)
    private var fbo: FrameBuffer = FrameBuffer(THUMBNAIL_SIZE, THUMBNAIL_SIZE)

    private val cameraTransform = Transform()
    private val transform = Transform()

    init {
        fbo.initialize()
    }

    fun renderThumbnail(model: `3dModel`): RhiTexture = textureFromPixels(renderPixels(model))

    /** RGBA8 rows bottom-up, [SIZE]×[SIZE]: the framebuffer as read back. */
    fun renderPixels(model: `3dModel`): ByteBuffer {
        // Called from the editor UI, possibly after ImGui drew: start from a clean slate like a frame does.
        val device = RhiContext.require()
        device.beginFrame()
        val cmd = device.commandList()
        cmd.beginPass(fbo.target, clear = CLEAR)

        val (cameraPos, lookAt) = computeCameraTransform(model)
        cameraTransform.translation.set(cameraPos)
        cameraTransform.lookAt(lookAt)

        transform.translation.set(0f, 0f, 0f)
        transform.rotation.set(0f, 0f, 0f)
        transform.scale.set(1f, 1f, 1f)

        val projectionMatrix = Matrix4f().perspective(Math.toRadians(45.0).toFloat(), 1.0f, 0.1f, 100f)
        val viewMatrix = Matrix4f()
            .rotate(cameraTransform.rotation.x.toRadiansF(), Vector3f(1f, 0f, 0f))
            .rotate(cameraTransform.rotation.y.toRadiansF(), WORLD_UP)
            .rotate(cameraTransform.rotation.z.toRadiansF(), Vector3f(0f, 0f, 1f))
            .translate(Vector3f(cameraPos).negate())
        shader.uploadMat4f(ShaderConst.Uniforms.PROJECTION_MATRIX, projectionMatrix)
        shader.uploadMat4f(ShaderConst.Uniforms.VIEW_MATRIX, viewMatrix)
        shader.uploadMat4f(ShaderConst.Uniforms.TRANSFORMATION_MATRIX, transform.worldMatrix)

        shader.uploadVec3f(ShaderConst.Uniforms.LIGHT_POSITION, Vector3f(5f, 5f, 5f))
        shader.uploadVec3f(ShaderConst.Uniforms.LIGHT_COLOR, Vector3f(2.0f, 2.0f, 2.0f))
        shader.uploadVec3f(ShaderConst.Uniforms.AMBIENT_LIGHT, Vector3f(0.8f, 0.8f, 0.8f))
        LightingUniformsLoader.disableShadows(shader)
        // Shared program with the geometry pass: switch off its sky lighting, whose textures are not bound here
        shader.uploadInt(ShaderConst.Uniforms.ENV_ENABLED, 0)

        modelRenderer.render(
            transform = transform,
            renderComponent = RenderComponent(model = model, castShadow = false, receiveShadow = false),
            shader = shader,
            cameraPosition = cameraPos
        )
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

    private fun computeCameraTransform(model: `3dModel`): Pair<Vector3f, Vector3f> {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE

        for (meshPart in model.mesh) {
            val vertices = meshPart.vertices
            var i = 0
            while (i < vertices.size) {
                val x = vertices[i]
                val y = vertices[i + 1]
                val z = vertices[i + 2]
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (z < minZ) minZ = z
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
                if (z > maxZ) maxZ = z
                i += 3
            }
        }

        if (minX > maxX) {
            minX = -0.5f; maxX = 0.5f
            minY = -0.5f; maxY = 0.5f
            minZ = -0.5f; maxZ = 0.5f
        }

        val center = Vector3f(
            (minX + maxX) / 2f,
            (minY + maxY) / 2f,
            (minZ + maxZ) / 2f
        )

        val size = Vector3f(maxX - minX, maxY - minY, maxZ - minZ)
        val maxDimension = max(size.x, max(size.y, size.z))

        // 2.5x the max dimension frames the model with a 45° FOV
        val distance = max(maxDimension * 2.5f, 2.0f)

        val cameraPos = Vector3f(center).add(Vector3f(distance * 0.5f, distance * 0.5f, distance * 0.5f))

        return Pair(cameraPos, center)
    }

    companion object {
        const val SIZE = THUMBNAIL_SIZE
    }

    /** Thumbnail textures are owned and deleted by ThumbnailCache. */
    fun destroy() {
        fbo.destroy()
    }
}
