package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.render.graph.RenderGraph
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.render.renderer.ShadowRenderer
import com.pafoid.skate.engine.render.renderer.SkyDomeRenderer
import com.pafoid.skate.engine.render.renderer.SkyboxRenderer
import com.pafoid.skate.engine.render.renderer.SplashRenderer
import com.pafoid.skate.engine.render.renderer.ThumbnailRenderer
import com.pafoid.skate.engine.render.renderer.passes.DebugPass
import com.pafoid.skate.engine.render.renderer.passes.GeometryPass
import com.pafoid.skate.engine.render.preview.SkinnedPreviewViewport
import com.pafoid.skate.engine.render.renderer.passes.ParticlePass
import com.pafoid.skate.engine.render.renderer.passes.PickingPass
import com.pafoid.skate.engine.render.renderer.passes.PostProcessPass
import com.pafoid.skate.engine.render.renderer.passes.SceneFrame
import com.pafoid.skate.engine.render.renderer.passes.SelectionOutlinePass
import com.pafoid.skate.engine.render.renderer.passes.TransparentPass
import com.pafoid.skate.engine.render.renderer.passes.WaterPass
import com.pafoid.skate.engine.render.renderer.passes.TerrainPass
import com.pafoid.skate.engine.render.renderer.passes.VegetationPass
import com.pafoid.skate.engine.render.renderer.passes.UiPass
import com.pafoid.skate.engine.render.renderer.passes.RenderPass

data class Shaders(
    val default: Shader,
    val debug: Shader,
    val batch: Shader,
    val picking: Shader,
    val picking3D: Shader,
    val skybox: Shader,
    val skyDome: Shader,
    val shadow: Shader,
    val splash: Shader,
    val texture3D: Shader,
)

data class Renderers(
    val skybox: SkyboxRenderer,
    val skyDome: SkyDomeRenderer,
    val model: ModelRenderer,
    val shadow: ShadowRenderer,
    val splash: SplashRenderer,
    val debug: DebugRenderer,
    val thumbnail: ThumbnailRenderer,
    /** Allocates its target on first use. */
    val skinnedPreview: SkinnedPreviewViewport,
)

data class RenderPasses(
    val picking: PickingPass,
    val geometry: GeometryPass,
    val terrain: TerrainPass,
    val vegetation: VegetationPass,
    val water: WaterPass,
    val transparent: TransparentPass,
    val sceneFrame: SceneFrame,
    val debug: DebugPass,
    val shadow: RenderPass,
    val postProcess: PostProcessPass,
    val ui: UiPass,
    val particles: ParticlePass,
    val selectionOutline: SelectionOutlinePass,
) {
    /**
     * Particles go before post-processing so they get bloom and tonemapping; the selection outline after it so it keeps
     * its colour, under the debug visuals; the runtime UI is last so post effects and debug lines never touch it.
     */
    fun inExecutionOrder(): List<RenderPass> =
        listOf(shadow, picking, geometry, terrain, vegetation, water, transparent, particles, postProcess, selectionOutline, debug, ui)
}

data class RenderResources(
    val shaders: Shaders,
    val frameBuffer: FrameBuffer,
    val pickingTexture: PickingTexture,
    val renderers: Renderers,
    val renderPasses: RenderPasses,
    val renderGraph: RenderGraph,
    val shadowMap: ShadowMap? = null,
    val localShadowMap: ShadowMap? = null,
)
