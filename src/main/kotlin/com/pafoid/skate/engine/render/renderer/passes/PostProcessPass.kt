package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.render.graph.RenderResourceIds
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.ColorTarget
import com.pafoid.skate.engine.render.FrameBuffer
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.post.PostProcessResolver
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiTexture
import com.pafoid.skate.engine.render.rhi.RhiVertexInput
import com.pafoid.skate.engine.render.state.PipelineCache
import com.pafoid.skate.engine.render.state.PipelineStates
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector2f

/**
 * Effects ping-pong between two scratch targets as planned by [PostChain]: no effect samples the texture it draws into
 * (that feedback loop is undefined in GL and produced mirrored, tiled garbage). The result is copied back into the
 * scene colour, so the viewport keeps showing [FrameBuffer.getTextureId] and the scene depth stays untouched for the
 * debug pass. Skipped without the scene framebuffer (`useFbo == false`).
 *
 * Each frame resolves the project defaults of [config], the scene's [PostProcessComponent] overrides and the quality
 * cap. Its stages show and edit the **authored** enable flags, saved in the project or the scene.
 *
 * @param settings The resolved state, rewritten every frame.
 */
open class PostProcessPass(
    private val frameBuffer: FrameBuffer,
    private val useFbo: Boolean,
    private val bloomShader: Shader,
    private val tonemapShader: Shader,
    private val gammaShader: Shader,
    private val fxaaShader: Shader,
    private val ssaoShader: Shader,
    private val vaoLoader: VAOLoader,
    private val settings: PostProcessSettings = PostProcessSettings(),
    val config: PostProcessConfig = PostProcessConfig(),
) : BaseRenderPass(), StagedRenderPass {

    override val name: String = "PostProcessPass"

    /** SSAO reads the depth; the ping-pong targets are internal and the result is blitted back. */
    override val inputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR, RenderResourceIds.SCENE_DEPTH)
    override val outputs: Set<String> = setOf(RenderResourceIds.SCENE_COLOR)

    override val description: String = "Applies the post-processing effect stack (bloom, tonemapping, gamma, FXAA, SSAO)"

    override val canDisable: Boolean = true

    private var fullscreenQuad: MeshPart? = null
    private val ping = ColorTarget()
    private val pong = ColorTarget()
    private val texelSize = Vector2f()

    /** The stage toggles edit its overrides. */
    private var lastScene: Scene? = null

    /** No allocation (runs every frame, and per stage in `RenderGraph.info()`), unlike `getComponent`. */
    private fun overridesOf(scene: Scene?): PostProcessComponent? =
        scene?.components?.firstOrNull { it is PostProcessComponent } as PostProcessComponent?

    fun resolve(scene: Scene?) {
        PostProcessResolver.resolve(config.projectDefaults, overridesOf(scene), config.quality, settings)
    }

    override fun execute(scene: Scene) {
        lastScene = scene
        if (!isEnabled || !useFbo) return
        resolve(scene)

        val effects = resolvedEffects()
        if (effects.isEmpty()) return
        val quad = getFullscreenQuad() ?: return

        val width = frameBuffer.width
        val height = frameBuffer.height
        ping.ensure(width, height)
        pong.ensure(width, height)
        val steps = PostChain.plan(effects.size)

        val input = quad.input ?: return
        val cmd = RhiContext.require().commandList()
        for (i in effects.indices) {
            cmd.beginPass(targetOf(steps[i].destination).target)
            apply(cmd, effects[i], textureOf(steps[i].source), input)
            cmd.endPass()
        }

        // Depth is left as the geometry pass wrote it.
        val result = targetOf(PostChain.resultTarget(effects.size))
        cmd.blit(result.target!!, frameBuffer.target)
    }

    private fun targetOf(target: PostChain.Target): ColorTarget = when (target) {
        PostChain.Target.PING -> ping
        PostChain.Target.PONG -> pong
        PostChain.Target.SCENE -> error("post effects never write the scene target")
    }

    private fun textureOf(target: PostChain.Target): RhiTexture? = when (target) {
        PostChain.Target.SCENE -> frameBuffer.target.colorTexture()
        PostChain.Target.PING -> ping.target?.colorTexture()
        PostChain.Target.PONG -> pong.target?.colorTexture()
    }

    private val pipelines = PipelineCache(PipelineStates.FULLSCREEN)

    private fun apply(cmd: RhiCommandList, effect: PostEffect, source: RhiTexture?, input: RhiVertexInput) {
        val shader = when (effect) {
            PostEffect.SSAO -> ssaoShader
            PostEffect.BLOOM -> bloomShader
            PostEffect.TONEMAPPING -> tonemapShader
            PostEffect.GAMMA_CORRECTION -> gammaShader
            PostEffect.FXAA -> fxaaShader
        }
        shader.start()
        when (effect) {
            PostEffect.SSAO -> {
                shader.uploadFloat(Uniforms.SSAO_RADIUS, settings.ssaoRadius)
                shader.uploadFloat(Uniforms.SSAO_INTENSITY, settings.ssaoIntensity)
                shader.uploadInt(Uniforms.SSAO_DEPTH_TEXTURE, 1)
                cmd.setTexture(1, frameBuffer.target.depthTexture())
            }
            PostEffect.BLOOM -> {
                shader.uploadFloat(Uniforms.BLOOM_INTENSITY, settings.bloomIntensity)
                shader.uploadFloat(Uniforms.BLOOM_THRESHOLD, settings.bloomThreshold)
            }
            PostEffect.TONEMAPPING -> shader.uploadFloat(Uniforms.ACES_EXPOSURE, settings.acesExposure)
            PostEffect.GAMMA_CORRECTION -> shader.uploadFloat(Uniforms.GAMMA_VALUE, settings.gammaValue)
            PostEffect.FXAA -> {
                shader.uploadFloat(Uniforms.FXAA_STRENGTH, settings.fxaaStrength)
                shader.uploadFloat(Uniforms.FXAA_EDGE_THRESHOLD, FxaaEdge.EDGE_THRESHOLD)
                shader.uploadFloat(Uniforms.FXAA_EDGE_THRESHOLD_MIN, FxaaEdge.EDGE_THRESHOLD_MIN)
                shader.uploadVec2f(Uniforms.FXAA_TEXEL_SIZE, texelSize.set(1f / frameBuffer.width, 1f / frameBuffer.height))
            }
        }
        shader.uploadTexture(Uniforms.TEXTURE, 0)
        cmd.setTexture(0, source)
        cmd.setPipeline(pipelines.get(shader, input.layout) ?: return)
        cmd.setVertexInput(input)
        cmd.drawIndexed(fullscreenQuad?.vertexCount ?: return)
        shader.stop()
    }

    /** Empty when the pass is disabled. */
    fun resolvedEffects(): List<PostEffect> = if (isEnabled) settings.enabledEffects() else emptyList()

    /** Read-only: it is rewritten every frame. */
    fun getSettings(): PostProcessSettings = settings

    /** After overrides and the quality cap. */
    fun isEffectEnabled(effect: PostEffect): Boolean = settings.isEnabled(effect)

    /** Before the quality cap. */
    fun isEffectAuthored(effect: PostEffect): Boolean =
        PostProcessResolver.authoredBoolean(config.projectDefaults, overridesOf(lastScene), PostProcessParam.toggleOf(effect))

    // Every effect, enabled or not, so tools can switch any back on. Stages edit the authored flag, in the scene when
    // it overrides it, else the project.
    override val stageCount: Int get() = STAGES.size
    override fun stageId(index: Int): String = STAGES[index].name
    override fun stageLabelKey(index: Int): String = STAGES[index].labelKey
    override fun isStageEnabled(index: Int): Boolean = isEffectAuthored(STAGES[index])
    override fun setStageEnabled(index: Int, enabled: Boolean): Boolean {
        PostProcessResolver.setAuthored(config, overridesOf(lastScene), PostProcessParam.toggleOf(STAGES[index]), enabled)
        return true
    }

    /** Without the scene framebuffer (exported games) the stack is skipped entirely. */
    override val stagesActive: Boolean get() = useFbo

    fun destroy() {
        fullscreenQuad?.let { vaoLoader.deleteVAO(it.vaoId) }
        fullscreenQuad = null
        pipelines.close()
        ping.destroy()
        pong.destroy()
        bloomShader.destroy()
        tonemapShader.destroy()
        gammaShader.destroy()
        fxaaShader.destroy()
        ssaoShader.destroy()
    }

    private fun getFullscreenQuad(): MeshPart? {
        if (fullscreenQuad == null) {
            fullscreenQuad = vaoLoader.loadToVAO(
                positions = floatArrayOf(
                    -1f, -1f, 0f,
                    1f, -1f, 0f,
                    1f, 1f, 0f,
                    -1f, 1f, 0f
                ),
                textureCoords = floatArrayOf(
                    0f, 0f,
                    1f, 0f,
                    1f, 1f,
                    0f, 1f
                ),
                normals = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f),
                indices = intArrayOf(0, 1, 2, 2, 3, 0)
            )
        }
        return fullscreenQuad
    }
}

private val STAGES = PostEffect.DEFAULT_PIPELINE
