package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.fog.FogUniforms
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.post.ToneUniforms
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.render.text.WorldTextAtlases
import com.pafoid.skate.engine.render.text.WorldTextList
import com.pafoid.skate.engine.render.text.WorldTextVertices
import com.pafoid.skate.engine.render.text.WorldTextView
import com.pafoid.skate.engine.render.ui.QuadStream
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector3f

/**
 * The scene's texts, far to near, depth tested and written, so water and transparent meshes drawn later tint the text
 * behind them and hide behind the text in front. Consecutive texts of one font share a draw: batching never changes
 * the order.
 */
@Suppress("LongParameterList")
class WorldTextPass(
    private val shader: () -> Shader?,
    /** `world_text.glsl` with PICKING. */
    private val pickingShader: () -> Shader?,
    private val texts: WorldTextList,
    private val frameBuffer: FrameBuffer,
    private val sceneFrame: SceneFrame,
    private val cameraManager: CameraManager,
    private val useFbo: Boolean = true,
    private val device: () -> RhiDevice = RhiContext::require,
) : BaseRenderPass() {

    override val name: String = "WorldTextPass"
    override val inputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH)
    override val outputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH)
    override val description: String = "Renders text placed in the scene"

    private val view = WorldTextView()
    private val glyphs = QuadStream(WorldTextVertices.LAYOUT, WorldTextVertices.FLOATS_PER_GLYPH, device)
    private val rectangles = QuadStream(WorldTextVertices.LAYOUT, WorldTextVertices.FLOATS_PER_GLYPH, device)
    private val atlases = WorldTextAtlases(device)
    private val pipelines = PipelineCache(PipelineStates.WORLD_TEXT, device)
    private val pickingPipelines = PipelineCache(PipelineStates.WORLD_TEXT_PICKING, device)
    private val presentedViewport = PresentedViewport()
    private val cameraPosition = Vector3f()
    private var vertices = FloatArray(0)

    /** Draw calls of the last frame. */
    var draws = 0
        private set

    override fun execute(scene: Scene) {
        draws = 0
        if (texts.labels.isEmpty() || !sceneFrame.began) return
        val program = shader() ?: return
        view.select(texts.labels, cameraManager.camera, eye())
        if (view.size > 0) draw(program)
        view.clear()
    }

    private fun draw(program: Shader) {
        val input = glyphs.upload(writeGlyphs(), view.glyphCount)
        val pipeline = pipelines.get(program, input.layout) ?: return
        val cmd = device().commandList()
        cmd.beginPass(
            if (useFbo) frameBuffer.sceneTarget else null,
            viewport = presentedViewport.of(frameBuffer, useFbo),
        )
        program.start()
        uploadCamera(program)
        program.uploadVec3f(Uniforms.CAMERA_POSITION, cameraPosition)
        program.uploadInt(Uniforms.TEXTURE, 0)
        ToneUniforms.upload(program)
        FogUniforms.upload(program, sceneFrame.environment)
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(input)
        drawRuns(cmd)
        program.stop()
        cmd.endPass()
    }

    private fun drawRuns(cmd: RhiCommandList) {
        var first = 0
        var count = 0
        for (i in 0 until view.size) {
            val label = view[i].label
            count += label.block.glyphCount
            if (i + 1 < view.size && view[i + 1].label.font === label.font) continue
            cmd.setTexture(0, atlases.of(label.font))
            cmd.drawIndexed(count * QuadStream.INDICES_PER_QUAD, first * QuadStream.INDICES_PER_QUAD)
            draws++
            first += count
            count = 0
        }
    }

    private fun writeGlyphs(): FloatArray {
        val out = verticesFor(view.glyphCount)
        var at = 0
        for (i in 0 until view.size) {
            val entry = view[i]
            at = WorldTextVertices.write(entry.label, entry.model, entry.fade, out, at)
        }
        return out
    }

    /** Whole rectangles, because thin strokes are hard to hit. Draws into the open picking target. */
    fun drawPicking(scene: Scene) {
        if (texts.labels.isEmpty()) return
        val program = pickingShader() ?: return
        view.select(texts.labels, cameraManager.camera, eye()) { PickingPass.isPickable(scene, it.entity) }
        if (view.size > 0) drawRectangles(program)
        view.clear()
    }

    private fun drawRectangles(program: Shader) {
        val out = verticesFor(view.size)
        var at = 0
        for (i in 0 until view.size) at = WorldTextVertices.writeBounds(view[i].label, view[i].model, out, at)
        val input = rectangles.upload(out, view.size)
        val pipeline = pickingPipelines.get(program, input.layout) ?: return
        val cmd = device().commandList()
        program.start()
        uploadCamera(program)
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(input)
        cmd.drawIndexed(view.size * QuadStream.INDICES_PER_QUAD)
        program.stop()
    }

    private fun uploadCamera(program: Shader) {
        program.uploadMat4f(Uniforms.PROJECTION, cameraManager.camera.projection)
        program.uploadMat4f(Uniforms.VIEW, cameraManager.camera.view)
    }

    private fun eye(): Vector3f = cameraManager.transform.worldMatrix.getTranslation(cameraPosition)

    private fun verticesFor(quads: Int): FloatArray {
        val floats = quads * WorldTextVertices.FLOATS_PER_GLYPH
        if (vertices.size < floats) vertices = FloatArray(maxOf(floats, vertices.size * 2))
        return vertices
    }

    fun destroy() {
        glyphs.destroy()
        rectangles.destroy()
        atlases.destroy()
        pipelines.close()
        pickingPipelines.close()
    }
}
