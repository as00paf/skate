package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.fog.FogUniforms
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.marks.MarkKind
import com.pafoid.skate.engine.render.marks.MarkRing
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.render.ui.QuadStream
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector3f

/**
 * The scene's surface marks over the opaque scene, one draw per [MarkKind]: tyre marks, then bullet holes. A kind's
 * buffer is written again only when one of its marks changed. When asked to prepare holes, it draws one of no size:
 * drivers finish compiling a program at its first draw.
 */
@Suppress("LongParameterList")
class SurfaceMarksPass(
    private val skidShader: () -> Shader?,
    private val holeShader: () -> Shader?,
    private val holeTexture: () -> RhiTexture?,
    private val frameBuffer: FrameBuffer,
    private val sceneFrame: SceneFrame,
    private val cameraManager: CameraManager,
    private val useFbo: Boolean = true,
    private val device: () -> RhiDevice = RhiContext::require,
) : BaseRenderPass() {

    override val name: String = "SurfaceMarksPass"
    override val inputs: Set<String> = setOf(
        RenderResourceIds.SHADOW_MAP, RenderResourceIds.LOCAL_SHADOW_MAP, RenderResourceIds.CLOUD_SHADOW_MAP,
        RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH,
    )
    override val optionalInputs: Set<String> =
        setOf(RenderResourceIds.SHADOW_MAP, RenderResourceIds.LOCAL_SHADOW_MAP, RenderResourceIds.CLOUD_SHADOW_MAP)
    override val outputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR)
    override val description: String = "Renders tyre marks and bullet holes on the scene's surfaces"

    private val skids = KindBuffer(MarkKind.SKID)
    private val holes = KindBuffer(MarkKind.HOLE)
    private val pipelines = PipelineCache(PipelineStates.SURFACE_MARKS, device)
    private val presentedViewport = PresentedViewport()
    private val cameraPosition = Vector3f()

    override fun execute(scene: Scene) {
        if (!sceneFrame.began) return
        cameraManager.transform.worldMatrix.getTranslation(cameraPosition)
        if (skids.collect(scene)) skidShader()?.let { program -> draw(program, skids) { uploadSkids(program) } }
        val marks = scene.surfaceMarks
        if (holes.collect(scene) || marks.holesRequested) {
            marks.holesRequested = false
            drawHoles()
        }
    }

    private fun uploadSkids(program: Shader) {
        program.uploadMat4f(Uniforms.PROJECTION, cameraManager.camera.projection)
        program.uploadMat4f(Uniforms.VIEW, cameraManager.camera.view)
        program.uploadVec3f(Uniforms.CAMERA_POSITION, cameraPosition)
        FogUniforms.upload(program, sceneFrame.environment)
    }

    private fun drawHoles() {
        val program = holeShader() ?: return
        val texture = holeTexture() ?: return
        draw(program, holes) {
            sceneFrame.prepare(program)
            sceneFrame.selectObjectLights(program, cameraPosition, HOLE_LIGHT_RADIUS)
            program.uploadInt(Uniforms.TEXTURE, 0)
            device().commandList().setTexture(0, texture)
        }
    }

    private inline fun draw(program: Shader, marks: KindBuffer, upload: () -> Unit) {
        val vertices = marks.upload()
        val pipeline = pipelines.get(program, vertices.layout) ?: return
        val cmd = device().commandList()
        cmd.beginPass(
            if (useFbo) frameBuffer.sceneTarget else null,
            viewport = presentedViewport.of(frameBuffer, useFbo),
        )
        program.start()
        upload()
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(vertices)
        cmd.drawIndexed(marks.quads * QuadStream.INDICES_PER_QUAD)
        program.stop()
        cmd.endPass()
    }

    fun destroy() {
        skids.destroy()
        holes.destroy()
        pipelines.close()
    }

    private inner class KindBuffer(private val kind: MarkKind) {
        private val stream = QuadStream(kind.layout, kind.floatsPerSegment, device)
        private var ring: MarkRing? = null
        private var input: RhiVertexInput? = null
        private var uploaded: MarkRing? = null
        private var revision = 0

        /** One, of no size, while there are no marks. */
        val quads: Int get() = maxOf(ring?.segmentCount ?: 0, 1)

        /** False when [scene] has no such marks. */
        fun collect(scene: Scene): Boolean {
            ring = scene.surfaceMarks.ring(kind).also { it.dropRemovedOwners() }
            return ring?.segmentCount != 0
        }

        fun upload(): RhiVertexInput {
            val marks = checkNotNull(ring) { "No $kind marks collected" }
            input?.takeIf { marks === uploaded && marks.revision == revision }?.let { return it }
            uploaded = marks
            revision = marks.revision
            return stream.upload(marks.vertices, quads).also { input = it }
        }

        fun destroy() {
            stream.destroy()
            ring = null
            input = null
            uploaded = null
        }
    }
}

/** Metres: one draw takes the strongest lights that reach this close to the camera, where holes are big enough. */
private const val HOLE_LIGHT_RADIUS = 30f
