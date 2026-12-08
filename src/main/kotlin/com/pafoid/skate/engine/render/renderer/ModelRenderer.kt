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

class ModelRenderer(
    private val debugRenderer: DebugRenderer,
    private val device: () -> RhiDevice = RhiContext::require,
    /** Builds instanced vertex inputs over uploaded meshes ([VAOLoader.instancedInput]); null disables instancing. */
    private val vaoLoader: VAOLoader? = null,
) {

    private val materialBinder = MaterialBinder { slot, texture -> device().commandList().setTexture(slot, texture.rhi) }
    private val sinks = java.util.IdentityHashMap<Shader, ShaderUniformSink>()

    /** Indexed by `2 * blended + doubleSided`, see [PipelineStates.mesh]. */
    private val pipelines = arrayOf(
        PipelineCache(PipelineStates.MESH_OPAQUE, device),
        PipelineCache(PipelineStates.MESH_OPAQUE_DOUBLE_SIDED, device),
        PipelineCache(PipelineStates.MESH_BLENDED, device),
        PipelineCache(PipelineStates.MESH_BLENDED_DOUBLE_SIDED, device),
    )

    private val maskPipeline = PipelineCache(PipelineStates.SELECTION_MASK, device)

    private fun sinkFor(shader: Shader) = sinks.getOrPut(shader) { ShaderUniformSink(shader) }

    private val surfaceTints = SurfaceTintUploads()
    private val tint = Vector4f()

    /** The surface debug view's tint of [material] (REN-60); uploads nothing while the view stays off. */
    private fun bindSurfaceTint(shader: Shader, material: Material) {
        if (surfaceTints.tint(shader, material, tint)) shader.uploadVec4f(Uniforms.SURFACE_TINT, tint)
    }

    private val boneColor = Vector3f(0f, 1f, 1f) // Cyan for bones

    /**
     * Renders a game object with full PBR shading and optional skeleton visualization. [simple] draws without PBR
     * (picking); [mask] is [simple] with the selection mask state (REN-58: no depth test, additive).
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

        // Upload global uniforms for this object
        shader.uploadMat4f(Uniforms.TRANSFORMATION_MATRIX, transform.worldMatrix)
        shader.uploadFloat(Uniforms.TEXTURE_SCALE, textureScale)
        if (!simple && cameraPosition != null) shader.uploadVec3f(Uniforms.CAMERA_POSITION, cameraPosition)

        val hasSkin = skeletonComponent != null
        shader.uploadBoolean(Uniforms.HAS_SKIN, hasSkin)
        // Must precede the draw calls below (the palette used to be uploaded after them, one draw late)
        if (skeletonComponent != null) SkinningUbo.bind(shader, skeletonComponent)

        // Render mesh if requested
        if (renderComponent.renderMode == RenderMode.MESH || renderComponent.renderMode == RenderMode.BOTH) {
            for (part in model.mesh) {
                if (!PartOverrides.isVisible(renderComponent, part)) continue
                when {
                    mask -> renderMeshPartSimple(part, shader, maskPipeline)
                    simple -> renderMeshPartSimple(part, shader)
                    // Picking and the selection mask keep the part's own material (its cut-out), as before REN-32
                    else -> renderMeshPart(part, shader, PartOverrides.materialOf(renderComponent, part))
                }
            }
        }

        if (hasSkin) {
            // Render skeleton if requested
            if (renderComponent.renderMode == RenderMode.SKELETON || renderComponent.renderMode == RenderMode.BOTH) {
                val skeleton = skeletonComponent.pose.skeleton
                visualizeBoneRecursive(skeleton.rootBone, skeleton, transform.worldMatrix)
            }
        }
    }

    /**
     * Renders a mesh part with full PBR material support: transparent parts blend over an opaque target without
     * writing depth, double-sided parts are not culled.
     */
    private fun renderMeshPart(
        part: MeshPart,
        shader: Shader,
        material: Material,
    ) {
        val input = part.input ?: return
        materialBinder.bind(material, sinkFor(shader))
        bindSurfaceTint(shader, material)
        draw(part, input, shader, blended = material.alphaMode == AlphaMode.BLEND, doubleSided = material.doubleSided)
    }

    /**
     * Renders a mesh part with minimal state (no PBR, never blended): the picking pass. Alpha-masked parts keep their
     * base color texture so cut-outs are not clickable. [pipeline] replaces the mesh state (the selection mask).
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

        // Alpha mode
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
     * Draws every instance of [batch] with one instanced call (REN-29 §4.1): [shader] is an `INSTANCED` variant that
     * reads the world matrix from the instance stream; the material binds as for a single mesh, with the same four
     * pipelines. [simple] is the picking path (no PBR). Returns false when nothing could be drawn.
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
        // Shadow casters use the shadow state (slope offset, depth clamp, both faces), like ShadowRenderer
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
        pipelines.forEach { it.close() }
        shadowPipelines.close()
        maskPipeline.close()
    }

    private fun visualizeBoneRecursive(bone: Bone, skeleton: Skeleton, modelMatrix: Matrix4f) {
        // Get the bone's world position from the skeleton's world transforms
        val boneWorldPos = Vector3f()
        bone.worldTransform.getTranslation(boneWorldPos)
        modelMatrix.transformPosition(boneWorldPos)

        for (child in bone.children) {
            // Get the child's world position
            val childWorldPos = Vector3f()
            child.worldTransform.getTranslation(childWorldPos)
            modelMatrix.transformPosition(childWorldPos)

            // Draw line from bone to child
            debugRenderer.addLine3D(boneWorldPos, childWorldPos, boneColor)

            // Recursively visualize the child's children
            visualizeBoneRecursive(child, skeleton, modelMatrix)
        }

        // Optionally draw a small box at the bone location for better visibility
        val boneRotation = Quaternionf()
        bone.worldTransform.getUnnormalizedRotation(boneRotation)
        debugRenderer.addBox3D(boneWorldPos, boneRotation, Vector3f(0.01f), boneColor)
    }
}
