package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.fog.FogUniforms
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.marks.MarkKind
import com.pafoid.skate.engine.render.marks.MarkRing
import com.pafoid.skate.engine.render.marks.SurfaceMarkVertices
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.render.ui.QuadStream
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector3f

/**
 * The scene's surface marks over the opaque scene, one draw per [MarkKind]. They only darken, so their order does not
 * matter; a kind's buffer is written again only when one of its marks changed.
 */
@Suppress("LongParameterList")
class SurfaceMarksPass(
    private val shader: () -> Shader?,
    private val frameBuffer: FrameBuffer,
    private val sceneFrame: SceneFrame,
    private val cameraManager: CameraManager,
    private val useFbo: Boolean = true,
    private val device: () -> RhiDevice = RhiContext::require,
) : BaseRenderPass() {

    override val name: String = "SurfaceMarksPass"
    override val inputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH)
    override val outputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR)
    override val description: String = "Renders tyre marks on the scene's surfaces"

    private val buffers = MarkKind.entries.map { KindBuffer(it) }
    private val pipelines = PipelineCache(PipelineStates.SURFACE_MARKS, device)
    private val presentedViewport = PresentedViewport()
    private val cameraPosition = Vector3f()

    override fun execute(scene: Scene) {
        if (!sceneFrame.began) return
        for (buffer in buffers) {
            val ring = scene.surfaceMarks.ring(buffer.kind)
            ring.dropRemovedOwners()
            if (ring.segmentCount > 0) shader()?.let { draw(it, buffer.upload(ring), ring.segmentCount) }
        }
    }

    private fun draw(program: Shader, vertices: RhiVertexInput, segments: Int) {
        val pipeline = pipelines.get(program, vertices.layout) ?: return
        val cmd = device().commandList()
        cmd.beginPass(if (useFbo) frameBuffer.target else null, viewport = presentedViewport.of(frameBuffer, useFbo))
        program.start()
        program.uploadMat4f(Uniforms.PROJECTION, cameraManager.camera.projection)
        program.uploadMat4f(Uniforms.VIEW, cameraManager.camera.view)
        val eye = cameraManager.transform.worldMatrix.getTranslation(cameraPosition)
        program.uploadVec3f(Uniforms.CAMERA_POSITION, eye)
        FogUniforms.upload(program, sceneFrame.environment)
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(vertices)
        cmd.drawIndexed(segments * QuadStream.INDICES_PER_QUAD)
        program.stop()
        cmd.endPass()
    }

    fun destroy() {
        buffers.forEach { it.destroy() }
        pipelines.close()
    }

    private inner class KindBuffer(val kind: MarkKind) {
        private val quads = QuadStream(SurfaceMarkVertices.LAYOUT, SurfaceMarkVertices.FLOATS_PER_SEGMENT, device)
        private var input: RhiVertexInput? = null
        private var uploaded: MarkRing? = null
        private var revision = 0

        fun upload(ring: MarkRing): RhiVertexInput {
            input?.takeIf { ring === uploaded && ring.revision == revision }?.let { return it }
            uploaded = ring
            revision = ring.revision
            return quads.upload(ring.vertices, ring.segmentCount).also { input = it }
        }

        fun destroy() {
            quads.destroy()
            input = null
            uploaded = null
        }
    }
}
