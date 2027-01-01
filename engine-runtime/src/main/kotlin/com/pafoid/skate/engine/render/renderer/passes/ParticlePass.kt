package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.platform.memory.NativeMemory
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.data.VertexLayouts
import com.pafoid.skate.engine.render.fog.FogUniforms
import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.render.particles.ParticleSimulator
import com.pafoid.skate.engine.render.replay.ParticleTrack
import com.pafoid.skate.engine.render.rhi.BlitMask
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import java.nio.FloatBuffer

/**
 * One instanced draw per emitter, depth-tested against the geometry without writing depth, before post-processing. A
 * frame with a soft emitter copies the scene depth first, for it to fade against. Without [useFbo] the back buffer's
 * depth cannot be read, so nothing fades.
 *
 * Emitters with [ParticleEmitter.lit] draw with [litShader] and the frame's light from [sceneFrame], each with the
 * strongest lights that reach its particles. It is asked for when play starts, for the dust gameplay raises later,
 * or as soon as the scene has such an emitter, so the first particles do not wait for the compiler. While it is
 * missing, they draw unlit.
 *
 * @param texture Results are cached per path.
 */
@Suppress("LongParameterList")
class ParticlePass(
    private val shader: Shader,
    private val frameBuffer: FrameBuffer,
    private val useFbo: Boolean,
    private val cameraManager: CameraManager,
    private val sceneFrame: SceneFrame? = null,
    private val litShader: () -> Shader? = { null },
    private val device: () -> RhiDevice = RhiContext::require,
    private val texture: (String) -> RhiTexture?,
) : BaseRenderPass() {

    override val name: String = "ParticlePass"
    override val inputs: Set<String> = setOf(
        RenderResourceIds.SHADOW_MAP, RenderResourceIds.LOCAL_SHADOW_MAP, RenderResourceIds.CLOUD_SHADOW_MAP,
        RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH,
    )
    override val optionalInputs: Set<String> =
        setOf(RenderResourceIds.SHADOW_MAP, RenderResourceIds.LOCAL_SHADOW_MAP, RenderResourceIds.CLOUD_SHADOW_MAP)
    override val outputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR)
    override val description: String = "Renders particle emitters as instanced billboards"

    private var input: RhiVertexInput? = null
    private var quadVbo: RhiBuffer? = null
    private var instanceVbo: RhiBuffer? = null
    private var instanceCapacity = 0
    private var instanceData: FloatBuffer? = null
    private val textures = HashMap<String, RhiTexture>()
    private val alphaPipelines = PipelineCache(PipelineStates.PARTICLES, device)
    private val additivePipelines = PipelineCache(PipelineStates.PARTICLES_ADDITIVE, device)
    private val color = Vector4f()
    private val uv = FloatArray(4)

    private val cameraPosition = Vector3f()
    private val inverseProjection = Matrix4f()
    private val center = Vector3f()
    private var litPrepared = false

    /** Null until a soft emitter is drawn. */
    private var depthCopy: RhiRenderTarget? = null

    override fun execute(scene: Scene) {
        val all = ParticleTrack.replayed(scene) ?: scene.getAllComponents<ParticleEmitter>()
            .filter { it.enabled && it.gameObject?.isVisible == true }
        val litProgram = litProgram(scene, all)
        val emitters = all.filter { it.runtime.pool.count > 0 }
        if (emitters.isEmpty()) return

        val cmd = device().commandList()
        val sceneDepth = if (useFbo && emitters.any { it.softness > 0f }) copyDepth(cmd) else null
        cmd.beginPass(
            if (useFbo) frameBuffer.sceneTarget else null,
            viewport = presentedViewport.of(frameBuffer, useFbo),
        )
        if (input == null) createBuffers()
        val vertexInput = input ?: return

        cmd.setTexture(DEPTH_SLOT, sceneDepth)
        cmd.setVertexInput(vertexInput)
        val environment = scene.getComponent<EnvironmentComponent>()?.takeIf { it.enabled }
        var bound: Shader? = null
        for (emitter in emitters) {
            val program = litProgram?.takeIf { emitter.lit } ?: shader
            if (program !== bound) {
                bound?.stop()
                bind(program, environment)
                bound = program
            }
            if (program === litProgram) {
                val radius = emitter.runtime.pool.bounds(center)
                sceneFrame?.selectObjectLights(program, center, radius)
                program.uploadFloat(LIT_BRIGHTNESS, emitter.litBrightness.coerceAtLeast(0f))
            }
            draw(cmd, program, vertexInput, emitter, readsDepth = sceneDepth != null)
        }
        bound?.stop()
        cmd.endPass()
    }

    private fun litProgram(scene: Scene, emitters: List<ParticleEmitter>): Shader? {
        val isLit = emitters.any { it.lit }
        if (!isLit && (litPrepared || !scene.isRunning)) return null
        litPrepared = true
        return litShader()?.takeIf { isLit && sceneFrame?.began == true }
    }

    private fun bind(program: Shader, environment: EnvironmentComponent?) {
        val camera = cameraManager.camera
        program.start()
        if (program !== shader) sceneFrame?.prepare(program)
        program.uploadMat4f("uProjection", camera.projection)
        program.uploadMat4f("uView", camera.view)
        program.uploadInt("uTexture", 0)
        program.uploadInt(Uniforms.SCENE_DEPTH, DEPTH_SLOT)
        program.uploadMat4f(Uniforms.INVERSE_PROJECTION, camera.projection.invert(inverseProjection))
        FogUniforms.upload(program, environment)
        cameraManager.transform.worldMatrix.getTranslation(cameraPosition)
        program.uploadVec3f(Uniforms.CAMERA_POSITION, cameraPosition)
    }

    private val presentedViewport = PresentedViewport()

    private fun copyDepth(cmd: RhiCommandList): RhiTexture? {
        val source = frameBuffer.sceneTarget
        val copy = depthCopy
            ?: device().createRenderTarget(depthCopyDesc(source.width, source.height)).also { depthCopy = it }
        copy.resize(source.width, source.height)
        cmd.blit(source, copy, filter = Filter.NEAREST, mask = BlitMask.DEPTH)
        return copy.depthTexture()
    }

    private fun draw(
        cmd: RhiCommandList,
        program: Shader,
        vertexInput: RhiVertexInput,
        emitter: ParticleEmitter,
        readsDepth: Boolean,
    ) {
        val pool = emitter.runtime.pool
        val count = pool.count
        val instances = checkNotNull(instanceVbo) { "The particle buffers were not created" }
        val buffer = instanceBuffer(instances, count)
        buffer.clear()
        for (i in 0 until count) {
            val t = pool.normalizedAge(i)
            ParticleSimulator.colorAt(emitter, t, color)
            ParticleSimulator.uvRect(emitter, ParticleSimulator.frameAt(emitter, t), uv)
            buffer.put(pool.posX[i]).put(pool.posY[i]).put(pool.posZ[i]).put(ParticleSimulator.sizeAt(emitter, t))
            buffer.put(color.x).put(color.y).put(color.z).put(color.w)
            buffer.put(uv)
        }
        buffer.flip()
        instances.update(0, buffer)

        val tex = emitter.texturePath.takeIf { it.isNotBlank() }?.let { path ->
            textures[path] ?: texture(path)?.also { textures[path] = it }
        }
        program.uploadInt("uHasTexture", if (tex != null) 1 else 0)
        program.uploadInt("uAdditive", if (emitter.additive) 1 else 0)
        program.uploadFloat(SOFTNESS, if (readsDepth) emitter.softness.coerceAtLeast(0f) else 0f)
        cmd.setTexture(0, tex)

        val pipelines = if (emitter.additive) additivePipelines else alphaPipelines
        cmd.setPipeline(pipelines.get(program, vertexInput.layout) ?: return)
        cmd.draw(4, 0, instances = count)
    }

    private fun instanceBuffer(instances: RhiBuffer, count: Int): FloatBuffer {
        val current = instanceData
        if (current != null && count <= instanceCapacity) return current
        val capacity = maxOf(count, instanceCapacity * 2, 256)
        current?.let { NativeMemory.free(it) }
        val buffer = NativeMemory.allocFloats(capacity * FLOATS_PER_INSTANCE)
        instanceData = buffer
        instanceCapacity = capacity
        instances.resize(capacity.toLong() * FLOATS_PER_INSTANCE * Float.SIZE_BYTES)
        return buffer
    }

    /** The instance buffer is sized by the first draw; the vertex input only needs the buffer object. */
    private fun createBuffers() {
        val device = device()
        val quad = device.createBuffer(
            BufferUsage.VERTEX, BufferUpdate.STATIC, floatArrayOf(-0.5f, -0.5f, 0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f),
        )
        val instances = device.createBuffer(BufferUsage.INSTANCE, BufferUpdate.STREAM, FloatArray(0))
        quadVbo = quad
        instanceVbo = instances
        input = device.createVertexInput(device.createVertexLayout(VertexLayouts.PARTICLES), listOf(quad, instances))
    }

    fun destroy() {
        input?.close()
        quadVbo?.close()
        instanceVbo?.close()
        input = null; quadVbo = null; instanceVbo = null; instanceCapacity = 0
        instanceData?.let { NativeMemory.free(it) }
        instanceData = null
        depthCopy?.close()
        depthCopy = null
        textures.clear()
        alphaPipelines.close()
        additivePipelines.close()
    }
}

internal const val SOFTNESS = "uSoftness"
private const val LIT_BRIGHTNESS = "uLitBrightness"
private const val DEPTH_SLOT = 1

private fun depthCopyDesc(width: Int, height: Int) = RenderTargetDesc(
    width, height, colors = emptyList(), depth = PixelFormat.DEPTH32F,
    depthSampler = SamplerDesc(Filter.NEAREST, Filter.NEAREST, Wrap.CLAMP_TO_EDGE),
)

private const val FLOATS_PER_INSTANCE = VertexLayouts.PARTICLE_FLOATS_PER_INSTANCE
