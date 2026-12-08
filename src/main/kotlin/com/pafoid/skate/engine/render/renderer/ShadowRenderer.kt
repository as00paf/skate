package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.lighting.ModelBounds
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.render.shadow.CascadeFit
import com.pafoid.skate.engine.render.shadow.ShadowCulling
import com.pafoid.skate.engine.render.shadow.ShadowSignature
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import com.pafoid.skate.engine.utils.TextureSlots
import org.joml.Matrix4f
import org.joml.Vector3f

/** A shadow-casting object with its world bounding sphere, gathered once per frame. */
/**
 * Shadow casters that are not render components (terrain, REN-28 §4.2): collected with the meshes, part of each
 * layer's content signature, and drawn after the meshes with their own depth-only program.
 */
interface ShadowCasterSource {
    fun collect(root: GameObject)
    fun signature(seed: Long): Long
    /** Draws into the bound shadow layer; may switch programs (the renderer restarts its own afterwards). */
    fun draw(lightMatrix: Matrix4f)
}

class ShadowCaster {
    lateinit var renderComponent: RenderComponent
    lateinit var transform: Transform
    var skeleton: SkeletonComponent? = null
    /** The world matrix the caster draws with: its own, or its skinning ancestor's (REN-32). */
    lateinit var drawTransform: Transform
    val center = Vector3f()
    var radius = 0f
}

/**
 * Draws shadow casters into the currently bound shadow-map layer with the depth-only shadow shader.
 *
 * Per frame: [collect] the casters once, then [begin], one draw call per layer ([drawCascade] / [drawLocal], each
 * culling casters by bounding sphere), then [end]. The pipeline ([PipelineStates.SHADOW]) culls no faces so open
 * meshes (planes, decks) still cast; acne is handled by its slope-scaled polygon offset plus the receiver normal
 * offset in the main shader.
 */
class ShadowRenderer(
    private val shadowShader: Shader,
    private val alphaTestShader: Shader = shadowShader,
) {
    /** Non-mesh casters (terrain), drawn after the meshes in every layer. */
    val sources = ArrayList<ShadowCasterSource>()

    private val pool = ArrayList<ShadowCaster>()
    private val casters = ArrayList<ShadowCaster>()
    private val pipelines = PipelineCache(PipelineStates.SHADOW)

    /**
     * Gathers every rendered object under [root] at any depth ([RenderTraversal]: hidden or disabled subtrees are
     * skipped) with an enabled `castShadow` render component, and computes its bounds.
     */
    fun collect(root: GameObject): List<ShadowCaster> {
        casters.clear()
        RenderTraversal.forEachRendered(root) { go -> collectOne(go) }
        sources.forEach { it.collect(root) }
        return casters
    }

    private fun collectOne(go: GameObject) {
        val rc = go.getComponent<RenderComponent>()?.takeIf { it.enabled && it.castShadow } ?: return
        val model = rc.model ?: return
        val transform = go.getComponent<Transform>()?.takeIf { it.enabled } ?: return
        val caster = if (casters.size < pool.size) pool[casters.size] else ShadowCaster().also { pool.add(it) }
        caster.renderComponent = rc
        caster.transform = transform
        caster.skeleton = SkinSource.skeletonOf(go, model)
        caster.drawTransform = SkinSource.transformOf(go, model, transform)
        caster.radius = ModelBounds.of(model).toWorld(transform.worldMatrix, caster.center) *
            (if (caster.skeleton != null) SKINNED_BOUNDS_SCALE else 1f)
        casters.add(caster)
    }

    fun begin() {
        shadowShader.start()
    }

    fun end() {
        shadowShader.stop()
    }

    /** Content signature of cascade [fit]: its matrix plus every caster [drawCascade] would draw. */
    fun cascadeSignature(fit: CascadeFit): Long {
        var h = ShadowSignature.mix(ShadowSignature.SEED, fit.matrix)
        for (c in casters) if (ShadowCulling.intersectsCascade(fit, c.center, c.radius)) h = casterSignature(h, c)
        for (source in sources) h = source.signature(h)
        return h
    }

    /** Content signature of a local light layer: its matrix plus every caster [drawLocal] would draw. */
    fun localSignature(lightPosition: Vector3f, range: Float, matrix: Matrix4f): Long {
        var h = ShadowSignature.mix(ShadowSignature.SEED, matrix)
        for (c in casters) if (ShadowCulling.intersectsLight(lightPosition, range, c.center, c.radius)) h = casterSignature(h, c)
        for (source in sources) h = source.signature(h)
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
        if (model != null) for (part in model.mesh) {
            if (!PartOverrides.isVisible(rc, part)) { h = ShadowSignature.mix(h, -1); continue }
            val m = PartOverrides.materialOf(rc, part)
            h = ShadowSignature.mix(h, m.alphaMode.ordinal)
            if (m.alphaMode != AlphaMode.MASK) continue
            h = ShadowSignature.mix(h, m.alphaCutoff)
            h = ShadowSignature.mix(h, m.baseColorTexture?.texId ?: 0)
        }
        return h
    }

    /** Draws casters overlapping cascade [fit]; returns how many were drawn. */
    fun drawCascade(fit: CascadeFit): Int {
        selected.clear()
        for (c in casters) if (ShadowCulling.intersectsCascade(fit, c.center, c.radius)) selected.add(c)
        drawSelected(fit.matrix)
        return selected.size
    }

    /** Draws casters inside the light's sphere of influence with [matrix]; returns how many were drawn. */
    fun drawLocal(lightPosition: Vector3f, range: Float, matrix: Matrix4f): Int {
        selected.clear()
        for (c in casters) if (ShadowCulling.intersectsLight(lightPosition, range, c.center, c.radius)) selected.add(c)
        drawSelected(matrix)
        return selected.size
    }

    private val selected = ArrayList<ShadowCaster>()

    /**
     * Opaque and blended parts first with the discard-free shader (fast depth-only path), then alpha-masked parts with
     * the ALPHA_TEST variant, so the program switches at most twice per layer.
     */
    private fun drawSelected(lightMatrix: Matrix4f) {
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
        for (source in sources) source.draw(lightMatrix)
        shadowShader.start()
    }

    /** Draws [caster]'s parts whose alpha mode matches [masked]; returns true if it has alpha-masked parts. */
    private fun draw(shader: Shader, caster: ShadowCaster, masked: Boolean): Boolean {
        val model = caster.renderComponent.model ?: return false
        val skeleton = caster.skeleton
        var hasMasked = false
        var prepared = false
        val cmd = RhiContext.require().commandList()
        val rc = caster.renderComponent
        for (part in model.mesh) {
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

    fun destroy() {
        pipelines.close()
        shadowShader.destroy()
        // alphaTestShader is a variant owned by the AssetsManager's variant cache
    }
}

/** Slope-scaled caster offset: pushes steep caster depths back, the main fix for acne on sloped receivers. */
private const val POLYGON_OFFSET_FACTOR = PipelineStates.SHADOW_OFFSET_FACTOR
private const val POLYGON_OFFSET_UNITS = PipelineStates.SHADOW_OFFSET_UNITS

/** Bind-pose bounds understate animated meshes; inflate so limbs do not pop out of the map. */
private const val SKINNED_BOUNDS_SCALE = 1.5f
