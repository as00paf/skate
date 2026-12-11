package com.pafoid.skate.engine.render.water

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.environment.OceanMask
import com.pafoid.skate.engine.environment.OceanRuntime
import com.pafoid.skate.engine.render.data.VertexLayouts
import com.pafoid.skate.engine.render.rhi.BufferUpdate
import com.pafoid.skate.engine.render.rhi.BufferUsage
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiBuffer
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.rhi.RhiVertexLayout
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.FrustumIntersection
import org.joml.Matrix4f
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import com.pafoid.skate.engine.platform.memory.NativeMemory
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws the infinite ocean (REN-29 §6.7) with the `water.glsl` OCEAN variant: the clipmap meshes of
 * [OceanMeshBuilder] (static, built once), placed around the camera each frame by uniforms only, each ring's
 * quadrants frustum-culled, then the flat horizon skirt out to the far plane. The [OceanMask] becomes an R8 texture,
 * uploaded again only when the mask changes ([OceanRuntime.maskVersion]).
 */
class OceanRenderer(private val device: () -> RhiDevice = RhiContext::require) {
    /** A bounded water that cuts the ocean: world centre, half size and yaw. */
    class Cut(val centerX: Float, val centerZ: Float, val halfX: Float, val halfZ: Float, val yaw: Float)

    private class GpuMesh(val mesh: OceanMeshBuilder.Mesh, val vertices: RhiBuffer, val indices: RhiBuffer, val input: RhiVertexInput) : AutoCloseable {
        override fun close() { input.close(); indices.close(); vertices.close() }
    }

    private var layout: RhiVertexLayout? = null
    private var patch: GpuMesh? = null
    private var ring: GpuMesh? = null
    private var skirt: GpuMesh? = null
    private val pipelines = PipelineCache(PipelineStates.WATER, device)

    private var maskTexture: RhiTexture? = null
    private var maskSource: OceanMask? = null
    private var maskVersion = Long.MIN_VALUE
    private var maskShoaling = Float.NaN

    private val placement = OceanMeshBuilder.Placement()
    private val frustum = FrustumIntersection()
    private val viewProjection = Matrix4f()
    private val vec2 = Vector2f()
    private val vec3 = Vector3f()
    private val vec4 = Vector4f()

    /** Draw calls and culled quadrants of the last [draw] (stats, tests). */
    var drawsIssued = 0
        private set
    var quadrantsCulled = 0
        private set

    /** The placement of the last [draw]. */
    val lastPlacement: OceanMeshBuilder.Placement get() = placement

    /**
     * Uploads the ocean uniforms and the mask to [shader] (bound, frame and material uniforms already uploaded; the
     * waves configured in [OceanRuntime.waves]) and draws the rings and the skirt.
     */
    fun draw(shader: Shader, ocean: OceanComponent, camera: CameraComponent, cameraPosition: Vector3f, time: Float, cuts: List<Cut>) {
        val runtime = ocean.runtime
        val waves = runtime.waves
        val d = device()
        val vertexLayout = layout ?: d.createVertexLayout(VertexLayouts.WATER).also { layout = it }
        val patch = patch ?: upload(d, vertexLayout, OceanMeshBuilder.patch()).also { patch = it }
        val ring = ring ?: upload(d, vertexLayout, OceanMeshBuilder.ring()).also { ring = it }
        val skirt = skirt ?: upload(d, vertexLayout, OceanMeshBuilder.skirt()).also { skirt = it }
        val pipeline = pipelines.get(shader, vertexLayout) ?: return

        shader.uploadFloat(Uniforms.WATER_TIME, time)
        WaterRenderer.uploadWaves(shader, waves, vec4)
        shader.uploadFloat(Uniforms.WATER_DEPTH, FALLBACK_DEPTH)
        shader.uploadInt(Uniforms.WATER_RECEIVE_SHADOWS, if (ocean.receiveShadows) 1 else 0)
        shader.uploadVec2f(Uniforms.WATER_FLOW, vec2.set(ocean.current))
        shader.uploadFloat(Uniforms.OCEAN_SEA_LEVEL, ocean.seaLevel)
        shader.uploadVec3f(Uniforms.OCEAN_CAMERA, cameraPosition)
        uploadMask(shader, runtime, ocean.shoalingDepth)
        shader.uploadFloat(Uniforms.OCEAN_SHOALING, ocean.shoalingDepth)
        shader.uploadFloat(Uniforms.OCEAN_BREAK_DEPTH, breakingDepth(waves.totalAmplitude))
        uploadCuts(shader, cuts)

        val seaLevel = ocean.seaLevel
        OceanMeshBuilder.place(cameraPosition.x, cameraPosition.y, cameraPosition.z, seaLevel, ocean.quadSize.coerceAtLeast(OceanComponent.MIN_QUAD_SIZE), placement)
        frustum.set(viewProjection.set(camera.projection).mul(camera.view))
        val crest = waves.totalAmplitude + 1f
        val cmd = d.commandList()
        cmd.setPipeline(pipeline)
        drawsIssued = 0
        quadrantsCulled = 0
        for (r in 0 until placement.count) {
            val p = placement.rings[r]
            val mesh = if (p.patch) patch else ring
            shader.uploadVec4f(Uniforms.OCEAN_RING, vec4.set(p.originX, p.originZ, p.quadSize, 0f))
            cmd.setVertexInput(mesh.input)
            val h = p.halfExtent
            for (q in 0 until 4) {
                val count = mesh.mesh.quadrantCount[q]
                if (count == 0) continue
                val minX = if (q and 1 == 0) p.originX - h else p.originX
                val minZ = if (q and 2 == 0) p.originZ - h else p.originZ
                if (!frustum.testAab(minX, seaLevel - crest, minZ, minX + h, seaLevel + crest, minZ + h)) { quadrantsCulled++; continue }
                cmd.drawIndexed(count, mesh.mesh.quadrantFirst[q])
                drawsIssued++
            }
        }
        // Horizon skirt: from just inside the last ring to past the far plane, flat at sea level
        val last = placement.last
        val outer = maxOf(camera.farPlane * SKIRT_FAR_MARGIN, placement.skirtInner * 2f)
        shader.uploadVec4f(Uniforms.OCEAN_RING, vec4.set(last.originX, last.originZ, last.quadSize, 1f))
        shader.uploadVec2f(Uniforms.OCEAN_SKIRT, vec2.set(placement.skirtInner, outer))
        cmd.setVertexInput(skirt.input)
        cmd.drawIndexed(skirt.mesh.indices.size)
        drawsIssued++
    }

    private fun upload(d: RhiDevice, layout: RhiVertexLayout, mesh: OceanMeshBuilder.Mesh): GpuMesh {
        val vbo = d.createBuffer(BufferUsage.VERTEX, BufferUpdate.STATIC, mesh.vertices)
        val ibo = d.createBuffer(BufferUsage.INDEX, BufferUpdate.STATIC, mesh.indices)
        return GpuMesh(mesh, vbo, ibo, d.createVertexInput(layout, listOf(vbo), ibo))
    }

    /** The mask texture, uploaded again when the mask or the shoaling depth changed; no mask: sea everywhere. */
    private fun uploadMask(shader: Shader, runtime: OceanRuntime, shoalingDepth: Float) {
        val mask = runtime.mask
        if (mask !== maskSource || runtime.maskVersion != maskVersion || shoalingDepth != maskShoaling) {
            maskSource = mask; maskVersion = runtime.maskVersion; maskShoaling = shoalingDepth
            if (mask == null) {
                maskTexture?.close(); maskTexture = null
            } else {
                val current = maskTexture
                val texture = if (current != null && current.desc.width == mask.side) current else {
                    current?.close()
                    // createTexture allocates no storage: allocate level 0, then fill it with an (unaligned) region upload
                    device().createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.R8, mask.side, mask.side, sampler = MASK_SAMPLER))
                        .also { it.upload(0, 0, null); maskTexture = it }
                }
                val bytes = mask.texels(shoalingDepth)
                val buffer = NativeMemory.alloc(bytes.size)
                try {
                    buffer.put(bytes).flip()
                    texture.uploadRegion(0, 0, mask.side, mask.side, buffer)
                } finally {
                    NativeMemory.free(buffer)
                }
            }
        }
        val texture = maskTexture
        shader.uploadInt(Uniforms.OCEAN_MASK, Uniforms.OCEAN_MASK_UNIT)
        device().commandList().setTexture(Uniforms.OCEAN_MASK_UNIT, texture)
        if (texture == null || mask == null) {
            shader.uploadVec4f(Uniforms.OCEAN_MASK_AREA, vec4.zero())
        } else {
            // Texel centres sit on the mask's cells
            val size = mask.side * mask.spacing
            val half = mask.spacing * 0.5f
            shader.uploadVec4f(Uniforms.OCEAN_MASK_AREA, vec4.set(mask.originX - half, mask.originZ - half, 1f / size, 1f / size))
        }
    }

    private fun uploadCuts(shader: Shader, cuts: List<Cut>) {
        val n = minOf(cuts.size, MAX_CUTS)
        shader.uploadInt(Uniforms.OCEAN_CUT_COUNT, n)
        for (i in 0 until n) {
            val c = cuts[i]
            shader.uploadVec4f(Uniforms.OCEAN_CUT_A[i], vec4.set(c.centerX, c.centerZ, c.halfX, c.halfZ))
            shader.uploadVec4f(Uniforms.OCEAN_CUT_B[i], vec4.set(cos(c.yaw), sin(c.yaw), 0f, 0f))
        }
    }

    fun destroy() {
        patch?.close(); patch = null
        ring?.close(); ring = null
        skirt?.close(); skirt = null
        maskTexture?.close(); maskTexture = null
        maskSource = null; maskVersion = Long.MIN_VALUE
        layout?.close(); layout = null
        pipelines.close()
    }

    companion object {
        /** Bounded waters with `cutsOcean` beyond this are ignored (REN-29 §6.7). */
        const val MAX_CUTS = 8

        /**
         * Depth under which the sea's waves break into surf (REN-84): a wave breaks once it is higher than about 0.78
         * times the depth, so with every wave's crest on one another (height 2 × [totalAmplitude]) the surf starts at
         * 1.28 × that height. A calm sea has no surf.
         */
        fun breakingDepth(totalAmplitude: Float): Float = BREAKER_DEPTH_PER_HEIGHT * 2f * totalAmplitude.coerceAtLeast(0f)

        const val BREAKER_DEPTH_PER_HEIGHT = 1.28f

        /** Absorption depth where nothing is behind the sea surface (open ocean), in metres. */
        const val FALLBACK_DEPTH = 60f

        /** The skirt reaches past the far plane so its square covers the far-plane circle. */
        const val SKIRT_FAR_MARGIN = 1.5f

        private val MASK_SAMPLER = SamplerDesc(Filter.LINEAR, Filter.LINEAR, Wrap.CLAMP_TO_EDGE)

        /** The ocean cut-outs of the bounded waters drawn this frame (those with `cutsOcean`), at most [MAX_CUTS]. */
        fun cutsOf(draws: List<WaterRenderer.Draw>, out: MutableList<Cut>): MutableList<Cut> {
            out.clear()
            for (draw in draws) {
                if (!draw.water.cutsOcean || out.size >= MAX_CUTS) continue
                val m = draw.transform.worldMatrix
                out += Cut(m.m30(), m.m32(), draw.water.sizeX * 0.5f, draw.water.sizeZ * 0.5f, WaterRenderer.yawOf(m))
            }
            return out
        }
    }
}
