package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.foliage.FoliageImpostorBaker
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Vector3f
import java.awt.image.BufferedImage
import java.io.File
import java.nio.ByteBuffer
import javax.imageio.ImageIO

/**
 * Bakes a `MESH` foliage type's impostor atlas (REN-29 §4.3): its last LOD seen from [ImpostorFrame.VIEWS] angles
 * around Y, orthographic and unlit, once for albedo + alpha and once for object-space normals, read back and saved as
 * a PNG ([ImpostorFrame] gives the layout). Registered as AST-65's [com.pafoid.skate.engine.assets.foliage.FoliageImpostors.baker]:
 * it runs on the main thread when a `.skfoliage` is first used in the editor or changes. GL only for now (an offscreen
 * pass, like `ThumbnailRenderer`).
 */
class ImpostorBaker(
    private val modelRenderer: ModelRenderer,
    private val shader: () -> Shader?,
    private val loadModel: (String) -> `3dModel`?,
    private val device: () -> RhiDevice = RhiContext::require,
) : FoliageImpostorBaker {

    override fun bake(type: FoliageType, out: File): Boolean {
        if (type.kind != FoliageKind.MESH) return false
        val lod = type.effectiveLods().lastOrNull() ?: return false
        val model = runCatching { loadModel(lod.model) }.getOrNull() ?: return false
        val image = bakeImage(model, vertexColorTint = type.wind.profile != FoliageWindProfile.TREE) ?: return false
        out.parentFile?.mkdirs()
        return ImageIO.write(image, "png", out)
    }

    /** The atlas of [model] (null when the bake shader is missing). TREE models' vertex colours are wind weights. */
    fun bakeImage(model: `3dModel`, vertexColorTint: Boolean): BufferedImage? {
        val program = shader() ?: return null
        val frame = ImpostorFrame.of(model.mesh.map { it.vertices })
        val tile = ImpostorFrame.TILE
        val views = ImpostorFrame.VIEWS
        val width = tile * views
        val argb = IntArray(width * tile * 2)
        val device = device()
        val fbo = FrameBuffer(tile, tile, msaaSamples = 0, device = { device }).also { it.initialize() }
        val pixels = ByteBuffer.allocateDirect(tile * tile * 4)
        val transform = Transform()
        val renderComponent = RenderComponent(model = model, castShadow = false, receiveShadow = false)
        val half = frame.side * 0.5f
        val centre = Vector3f(0f, frame.bottom + half, 0f)
        val distance = frame.side * 2f + 1f
        val projection = Matrix4f().setOrtho(-half, half, -half, half, 0.01f, distance * 2f)
        val view = Matrix4f()
        val eye = Vector3f()
        try {
            device.beginFrame()
            program.start()
            program.uploadMat4f(Uniforms.PROJECTION_MATRIX, projection)
            program.uploadBoolean(VERTEX_COLOR_TINT, vertexColorTint)
            for (mode in 0..1) for (i in 0 until views) {
                val (dx, dz) = ImpostorFrame.viewDirection(i)
                eye.set(centre).add(dx * distance, 0f, dz * distance)
                view.setLookAt(eye, centre, WORLD_UP)
                val cmd = device.commandList()
                cmd.beginPass(fbo.target, clear = CLEAR)
                program.start()
                program.uploadMat4f(Uniforms.VIEW_MATRIX, view)
                program.uploadInt(BAKE_MODE, mode)
                modelRenderer.render(transform, renderComponent, program)
                cmd.endPass()
                pixels.clear()
                device.readPixels(fbo.target, 0, IntRect(0, 0, tile, tile), PixelFormat.RGBA8, pixels)
                // Read back bottom-up; the atlas image is top-down
                for (y in 0 until tile) for (x in 0 until tile) {
                    val o = ((tile - 1 - y) * tile + x) * 4
                    val a = pixels.get(o + 3).toInt() and 0xFF
                    val c = (a shl 24) or ((pixels.get(o).toInt() and 0xFF) shl 16) or
                        ((pixels.get(o + 1).toInt() and 0xFF) shl 8) or (pixels.get(o + 2).toInt() and 0xFF)
                    argb[(mode * tile + y) * width + i * tile + x] = if (a == 0) 0 else c
                }
            }
            program.stop()
        } finally {
            fbo.destroy()
            // Leave no cached binding behind for the frame that asked for the bake
            device.beginFrame()
        }
        ImpostorFrame.dilate(argb, width, tile * 2)
        return BufferedImage(width, tile * 2, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, width, tile * 2, argb, 0, width) }
    }

    companion object {
        const val BAKE_MODE = "uBakeMode"
        const val VERTEX_COLOR_TINT = "uVertexColorTint"
        private val CLEAR = ClearValues(floatArrayOf(0f, 0f, 0f, 0f), 1f)
    }
}
