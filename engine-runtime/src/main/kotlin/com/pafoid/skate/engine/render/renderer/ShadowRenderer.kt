package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.lighting.ModelBounds
import com.pafoid.skate.engine.render.lighting.SkinnedBounds
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.shadow.CascadeFit
import com.pafoid.skate.engine.render.shadow.LocalShadowVolume
import com.pafoid.skate.engine.render.shadow.ShadowCulling
import com.pafoid.skate.engine.render.shadow.ShadowSignature
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import com.pafoid.skate.engine.utils.TextureSlots
import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * Shadow casters that are not render components (terrain): part of each layer's content signature, drawn after the
 * meshes with their own depth-only program.
 */
interface ShadowCasterSource {
    fun collect(root: GameObject)
    fun signature(seed: Long): Long

    /** False leaves it out of that light's layer and signature. */
    fun reaches(volume: LocalShadowVolume): Boolean

    /** May switch programs; the renderer restarts its own afterwards. */
    fun draw(lightMatrix: Matrix4f)
}

class ShadowCaster {
    lateinit var renderComponent: RenderComponent
    lateinit var transform: Transform
    var skeleton: SkeletonComponent? = null
    /** Its own, or its skinning ancestor's. */
    lateinit var drawTransform: Transform
    val center = Vector3f()
    var radius = 0f
    /** What this caster draws (model, pose, materials), hashed once per [ShadowRenderer.collect]. */
    var signature = 0L
}

/**
 * [collect], [begin], one draw per layer, [end]. No face culling, so open meshes (planes, decks) still cast; acne is
 * handled by slope-scaled offset plus the receiver normal offset.
 */
class ShadowRenderer(
    private val shadowShader: Shader,
    private val alphaTestShader: Shader = shadowShader,
    private val merger: PartMerger? = null,
) {
    val sources = ArrayList<ShadowCasterSource>()

    private val pool = ArrayList<ShadowCaster>()
    private val casters = ArrayList<ShadowCaster>()
    private val skinnedBounds = SkinnedBounds()
    private val pipelines = PipelineCache(PipelineStates.SHADOW)

    /** Hidden or disabled subtrees are skipped ([RenderTraversal]). */
    fun collect(root: GameObject): List<ShadowCaster> {
        casters.clear()
        RenderTraversal.forEachRendered(root) { go ->
            RenderTraversal.forEachMesh(go) { if (it.castShadow) collectOne(go, it) }
        }
        sources.forEach { it.collect(root) }
        return casters
    }

    /**
     * The caster signature is computed once here, not per layer: every cascade and local face it touches mixes it in.
     */
    private fun collectOne(go: GameObject, rc: RenderComponent) {
        val model = rc.model ?: return
        val transform = go.getComponent<Transform>()?.takeIf { it.enabled } ?: return
        val caster = if (casters.size < pool.size) pool[casters.size] else ShadowCaster().also { pool.add(it) }
        caster.renderComponent = rc
        caster.transform = transform
        val skeleton = SkinSource.skeletonOf(go, model)
        caster.skeleton = skeleton
        caster.drawTransform = SkinSource.transformOf(go, model, transform)
        val bounds = ModelBounds.of(model)
        val world = caster.drawTransform.worldMatrix
        caster.radius = if (bounds.radius <= 0f) {
            Float.POSITIVE_INFINITY
        } else if (skeleton == null) {
            bounds.toWorld(world, caster.center)
        } else {
            skinnedBounds.toWorld(bounds, skeleton, world, caster.center)
        }
        caster.signature = casterSignature(ShadowSignature.SEED, caster)
        casters.add(caster)
    }

    fun begin() {
        shadowShader.start()
    }

    fun end() {
        shadowShader.stop()
    }

    /** Its matrix plus every caster [drawCascade] would draw. */
    fun cascadeSignature(fit: CascadeFit): Long {
        var h = ShadowSignature.mix(ShadowSignature.SEED, fit.matrix)
        for (c in casters) if (ShadowCulling.intersectsCascade(fit, c.center, c.radius)) h = ShadowSignature.mix(h, c.signature)
        for (source in sources) h = source.signature(h)
        return h
    }

    /** Its matrix plus every caster [drawLocal] would draw. */
    fun localSignature(volume: LocalShadowVolume, matrix: Matrix4f): Long {
        var h = ShadowSignature.mix(ShadowSignature.SEED, matrix)
        for (c in casters) if (volume.intersects(c.center, c.radius)) h = ShadowSignature.mix(h, c.signature)
        for (source in sources) if (source.reaches(volume)) h = source.signature(h)
        return h
    }

    private fun casterSignature(seed: Long, c: ShadowCaster): Long {
        var h = ShadowSignature.mix(seed, System.identityHashCode(c.renderComponent))
        val model = c.renderComponent.model
        h = ShadowSignature.mix(h, System.identityHashCode(model))
        h = ShadowSignature.mix(h, c.drawTransform.worldMatrix)
        val skeleton = c.skeleton
        if (skeleton != null) {
            h = ShadowSignature.mix(h, System.identityHashCode(skeleton))
            h = ShadowSignature.mix(h, skeleton.paletteVersion)
        }
        val rc = c.renderComponent
        for (part in model?.mesh.orEmpty()) {
            if (!PartOverrides.isVisible(rc, part)) {
                h = ShadowSignature.mix(h, -1)
                continue
            }
            val m = PartOverrides.materialOf(rc, part)
            h = ShadowSignature.mix(h, m.alphaMode.ordinal)
            h = ShadowSignature.mix(h, part.revision)
            if (m.alphaMode != AlphaMode.MASK) continue
            h = ShadowSignature.mix(h, m.alphaCutoff)
            h = ShadowSignature.mix(h, m.baseColorTexture?.texId ?: 0)
        }
        return h
    }

    /** Returns how many were drawn. */
    fun drawCascade(fit: CascadeFit): Int {
        selected.clear()
        for (c in casters) if (ShadowCulling.intersectsCascade(fit, c.center, c.radius)) selected.add(c)
        drawSelected(fit.matrix)
        return selected.size
    }

    /** Returns how many were drawn. */
    fun drawLocal(volume: LocalShadowVolume, matrix: Matrix4f): Int {
        selected.clear()
        for (c in casters) if (volume.intersects(c.center, c.radius)) selected.add(c)
        drawSelected(matrix, volume)
        return selected.size
    }

    private val selected = ArrayList<ShadowCaster>()

    /**
     * Discard-free shader first, then alpha-masked parts with the ALPHA_TEST variant, so the program switches at most
     * twice per layer.
     */
    private fun drawSelected(lightMatrix: Matrix4f, volume: LocalShadowVolume? = null) {
        shadowShader.uploadMat4f(Uniforms.LIGHT_SPACE_MATRIX, lightMatrix)
        var anyMasked = false
        for (c in selected) anyMasked = draw(shadowShader, c, masked = false) or anyMasked
        if (anyMasked) {
            alphaTestShader.start()
            alphaTestShader.uploadMat4f(Uniforms.LIGHT_SPACE_MATRIX, lightMatrix)
            for (c in selected) draw(alphaTestShader, c, masked = true)
            shadowShader.start()
        }
        if (sources.isEmpty()) return
        for (source in sources) if (volume == null || source.reaches(volume)) source.draw(lightMatrix)
        shadowShader.start()
    }

    /** Returns true if it has alpha-masked parts. */
    private fun draw(shader: Shader, caster: ShadowCaster, masked: Boolean): Boolean {
        val model = caster.renderComponent.model ?: return false
        val skeleton = caster.skeleton
        var hasMasked = false
        var prepared = false
        val cmd = RhiContext.require().commandList()
        val rc = caster.renderComponent
        val parts = merger?.partsOf(rc, model) ?: model.mesh
        for (i in parts.indices) {
            val part = parts[i]
            val input = part.input ?: continue
            if (!PartOverrides.isVisible(rc, part)) continue
            val material = PartOverrides.materialOf(rc, part)
            val isMasked = material.alphaMode == AlphaMode.MASK && material.baseColorTexture != null
            hasMasked = hasMasked || isMasked
            if (isMasked != masked) continue
            if (!prepared) {
                shader.uploadMat4f(Uniforms.MODEL_MATRIX, caster.drawTransform.worldMatrix)
                if (skeleton != null) SkinningUbo.bind(shader, skeleton)
                shader.uploadBoolean(Uniforms.HAS_SKIN, skeleton != null)
                prepared = true
            }
            if (isMasked) {
                shader.uploadInt(Uniforms.ALPHA_MODE, 1)
                shader.uploadFloat(Uniforms.ALPHA_CUTOFF, material.alphaCutoff)
                shader.uploadBoolean(Uniforms.HAS_BASE_COLOR_TEXTURE, true)
                material.baseColorTexture?.let { cmd.setTexture(TextureSlots.BASE_COLOR, it.rhi) }
                shader.uploadInt(Uniforms.BASE_COLOR_TEXTURE, TextureSlots.BASE_COLOR)
            }
            cmd.setPipeline(pipelines.get(shader, input.layout) ?: continue)
            cmd.setVertexInput(input)
            cmd.drawIndexed(part.vertexCount)
        }
        return hasMasked
    }

    /** Leaves alphaTestShader to its owner, the AssetsManager's variant cache. */
    fun destroy() {
        pipelines.close()
        shadowShader.destroy()
    }
}
