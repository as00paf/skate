package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.data.RenderMode
import com.pafoid.skate.engine.render.instancing.InstanceBatch
import com.pafoid.skate.engine.render.material.MaterialBinder
import com.pafoid.skate.engine.render.material.ShaderUniformSink
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.render.terrain.SurfaceTintUploads
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import com.pafoid.skate.engine.utils.TextureSlots
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.joml.Vector4f
import java.util.IdentityHashMap

class ModelRenderer(
    private val debugRenderer: DebugRenderer,
    private val device: () -> RhiDevice = RhiContext::require,
    /** Null disables instancing. */
    private val vaoLoader: VAOLoader? = null,
) {
    /** The parts a component draws: same-material parts merged when it hides or overrides none. */
    val parts = PartMerger { vaoLoader }

    private val materialBinder = MaterialBinder { slot, texture -> device().commandList().setTexture(slot, texture.rhi) }
    private val sinks = IdentityHashMap<Shader, ShaderUniformSink>()

    /** Indexed by `2 * blended + doubleSided`, see [PipelineStates.mesh]. */
    private val pipelines = arrayOf(
        PipelineCache(PipelineStates.MESH_OPAQUE, device),
        PipelineCache(PipelineStates.MESH_OPAQUE_DOUBLE_SIDED, device),
        PipelineCache(PipelineStates.MESH_BLENDED, device),
        PipelineCache(PipelineStates.MESH_BLENDED_DOUBLE_SIDED, device),
    )

    private val maskPipeline = PipelineCache(PipelineStates.SELECTION_MASK, device)

    /** A hot reload swaps in a program without material uniforms: a new sink makes [materialBinder] upload again. */
    private fun sinkFor(shader: Shader): ShaderUniformSink =
        sinks[shader]?.takeIf { it.program === shader.rhi } ?: ShaderUniformSink(shader).also { sinks[shader] = it }

    private val surfaceTints = SurfaceTintUploads()
    private val tint = Vector4f()

    /** Uploads nothing while the surface debug view stays off. */
    private fun bindSurfaceTint(shader: Shader, material: Material) {
        if (surfaceTints.tint(shader, material, tint)) shader.uploadVec4f(Uniforms.SURFACE_TINT, tint)
    }

    private val boneColor = Vector3f(0f, 1f, 1f) // Cyan for bones

    /**
     * [simple] draws without PBR (picking); [mask] is [simple] with the selection mask state (no depth test, additive).
     * Binds the skin before any draw call. Picking and the selection mask keep the part's own material (its cut-out).
     */
    fun render(
        transform: Transform,
        renderComponent: RenderComponent,
        shader: Shader,
        cameraPosition: Vector3f? = null,
        skeletonComponent: SkeletonComponent? = null,
        simple: Boolean = false,
        mask: Boolean = false,
    ) {
        val model = renderComponent.model ?: return // No model to render
        val textureScale = renderComponent.textureScale

        shader.uploadMat4f(Uniforms.TRANSFORMATION_MATRIX, transform.worldMatrix)
        shader.uploadFloat(Uniforms.TEXTURE_SCALE, textureScale)
        if (!simple && cameraPosition != null) shader.uploadVec3f(Uniforms.CAMERA_POSITION, cameraPosition)

        val hasSkin = skeletonComponent != null
        shader.uploadBoolean(Uniforms.HAS_SKIN, hasSkin)
        if (skeletonComponent != null) SkinningUbo.bind(shader, skeletonComponent)

        if (renderComponent.renderMode == RenderMode.MESH || renderComponent.renderMode == RenderMode.BOTH) {
            val parts = parts.partsOf(renderComponent, model)
            for (i in parts.indices) {
                val part = parts[i]
                if (!PartOverrides.isVisible(renderComponent, part)) continue
                when {
                    mask -> renderMeshPartSimple(part, shader, maskPipeline)
                    simple -> renderMeshPartSimple(part, shader)
                    else -> renderMeshPart(part, shader, PartOverrides.materialOf(renderComponent, part))
                }
            }
        }

        if (hasSkin) {
            if (renderComponent.renderMode == RenderMode.SKELETON || renderComponent.renderMode == RenderMode.BOTH) {
                val skeleton = skeletonComponent.pose.skeleton
                visualizeBoneRecursive(skeleton.rootBone, skeleton, transform.worldMatrix)
            }
        }
    }

    /** Transparent parts blend over an opaque target without writing depth; double-sided parts are not culled. */
    private fun renderMeshPart(
        part: MeshPart,
        shader: Shader,
        material: Material,
    ) {
        val input = part.input ?: return
        materialBinder.bind(material, sinkFor(shader))
        bindSurfaceTint(shader, material)
        val unculled = material.doubleSided && !part.backFaces
        draw(part, input, shader, blended = material.alphaMode == AlphaMode.BLEND, doubleSided = unculled)
    }

    /**
     * Never blended. Alpha-masked parts keep their base colour texture so cut-outs are not clickable. [pipeline]
     * replaces the mesh state (the selection mask).
     */
    private fun renderMeshPartSimple(
        part: MeshPart,
        shader: Shader,
        pipeline: PipelineCache? = null,
    ) {
        val input = part.input ?: return
        val material = part.material

        material.baseColorTexture?.let {
            device().commandList().setTexture(TextureSlots.BASE_COLOR, it.rhi)
            shader.uploadInt(Uniforms.BASE_COLOR_TEXTURE, TextureSlots.BASE_COLOR)
        }
        shader.uploadBoolean("u_HasBaseColorTexture", material.baseColorTexture != null)

        val alphaInt = when (material.alphaMode) {
            AlphaMode.OPAQUE -> 0
            AlphaMode.MASK -> 1
            AlphaMode.BLEND -> 2
        }
        shader.uploadInt(Uniforms.ALPHA_MODE, alphaInt)
        shader.uploadFloat(Uniforms.ALPHA_CUTOFF, material.alphaCutoff)

        draw(part, input, shader, blended = false, doubleSided = material.doubleSided, override = pipeline)
    }

    private fun draw(
        part: MeshPart, input: RhiVertexInput, shader: Shader, blended: Boolean, doubleSided: Boolean, override: PipelineCache? = null,
    ) {
        val index = (if (blended) 2 else 0) + (if (doubleSided) 1 else 0)
        val pipeline = (override ?: pipelines[index]).get(shader, input.layout) ?: return
        val cmd = device().commandList()
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(input)
        cmd.drawIndexed(part.vertexCount)
    }

    /**
     * [shader] is an `INSTANCED` variant that reads the world matrix from the instance stream. [simple] is the picking
     * path. False when nothing could be drawn.
     */
    fun drawInstanced(batch: InstanceBatch, shader: Shader, simple: Boolean = false, count: Int = batch.count, shadow: Boolean = false): Boolean {
        val instancesToDraw = count.coerceIn(0, batch.count)
        if (instancesToDraw == 0) return false
        val loader = vaoLoader ?: return false
        val instances = batch.upload() ?: return false
        if (batch.onRelease == null) batch.onRelease = loader::releaseInstanced
        val input = loader.instancedInput(batch.part, instances) ?: return false
        val material = batch.material
        shader.uploadBoolean(Uniforms.HAS_SKIN, false)
        if (!simple && !shadow) {
            materialBinder.bind(material, sinkFor(shader))
            bindSurfaceTint(shader, material)
        }
        val blended = !simple && material.alphaMode == AlphaMode.BLEND
        val index = (if (blended) 2 else 0) + (if (material.doubleSided) 1 else 0)
        val pipeline = (if (shadow) shadowPipelines else pipelines[index]).get(shader, input.layout) ?: return false
        val cmd = device().commandList()
        cmd.setPipeline(pipeline)
        cmd.setVertexInput(input)
        cmd.drawIndexed(batch.part.vertexCount, instances = instancesToDraw)
        EngineStats.instancedDraws.incrementAndGet()
        EngineStats.instances.addAndGet(instancesToDraw)
        return true
    }

    private val shadowPipelines = PipelineCache(PipelineStates.SHADOW, device)

    fun destroy() {
        parts.destroy()
        pipelines.forEach { it.close() }
        shadowPipelines.close()
        maskPipeline.close()
    }

    private fun visualizeBoneRecursive(bone: Bone, skeleton: Skeleton, modelMatrix: Matrix4f) {
        val boneWorldPos = Vector3f()
        bone.worldTransform.getTranslation(boneWorldPos)
        modelMatrix.transformPosition(boneWorldPos)

        for (child in bone.children) {
            val childWorldPos = Vector3f()
            child.worldTransform.getTranslation(childWorldPos)
            modelMatrix.transformPosition(childWorldPos)

            debugRenderer.addLine3D(boneWorldPos, childWorldPos, boneColor)

            visualizeBoneRecursive(child, skeleton, modelMatrix)
        }

        val boneRotation = Quaternionf()
        bone.worldTransform.getUnnormalizedRotation(boneRotation)
        debugRenderer.addBox3D(boneWorldPos, boneRotation, Vector3f(0.01f), boneColor)
    }
}
