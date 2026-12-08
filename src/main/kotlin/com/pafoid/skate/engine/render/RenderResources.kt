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

/**
 * Container for all shader resources used by the rendering pipeline.
 *
 * @param default The main 3D PBR shader for mesh rendering
 * @param debug The debug visualization shader for lines and shapes
 * @param batch The 2D sprite batch shader
 * @param picking The 2D picking shader for sprite selection
 * @param picking3D The 3D picking shader for mesh selection
 * @param skybox The cube map skybox shader
 * @param skyDome The HDRI sky dome shader
 * @param shadow The shadow mapping shader for depth-only rendering
 * @param splash The splash screen shader
 * @param texture3D The 3D texture shader
 */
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

/**
 * Container for all renderer instances.
 *
 * @param skybox Renders the cube map skybox
 * @param skyDome Renders the HDRI sky dome
 * @param model Renders 3D meshes with PBR materials
 * @param shadow Renders shadow-casting objects to shadow map
 * @param splash Renders the splash screen quad
 */
data class Renderers(
    val skybox: SkyboxRenderer,
    val skyDome: SkyDomeRenderer,
    val model: ModelRenderer,
    val shadow: ShadowRenderer,
    val splash: SplashRenderer,
    val debug: DebugRenderer,
    val thumbnail: ThumbnailRenderer,
    /** Offscreen skinned-model preview for the Animation Editor (REN-33); allocates its target on first use. */
    val skinnedPreview: SkinnedPreviewViewport,
)

/**
 * Container for all render passes in the pipeline.
 *
 * @param picking Renders object IDs for mouse selection
 * @param geometry Renders opaque meshes, sprites and the sky with PBR shading
 * @param terrain Draws terrain chunks after opaque geometry (REN-28 §4)
 * @param vegetation Draws foliage patches (grass, bushes, trees) after terrain, before water (REN-29 §4.2)
 * @param water Draws water surfaces after opaque geometry, before transparent meshes (REN-29 §6.2)
 * @param transparent Draws the blended meshes after opaque geometry and water (REN-29 task 1)
 * @param sceneFrame Lights, shadows and IBL of the frame, shared by the lit colour passes (REN-29 task 1)
 * @param debug Renders debug visualization on top
 * @param shadow Renders depth-only shadow map pass
 * @param particles Draws particle emitters into the scene colour after geometry, before post-processing
 * @param postProcess Applies the post-processing effect stack (bloom, tonemapping, gamma, FXAA, SSAO)
 * @param ui Draws the runtime UI last, over post-processing and debug visuals
 * @param selectionOutline Outlines the selected and hovered objects in the editor, after post-processing (REN-58)
 */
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
     * Execution order of the frame. Terrain, water and then transparent meshes go after opaque geometry, particles before
     * post-processing so they get bloom/tonemapping; the selection outline after post-processing so it keeps its colour,
     * under the debug visuals (gizmos, colliders); the runtime UI is last so post effects and debug lines never touch it.
     */
    fun inExecutionOrder(): List<RenderPass> =
        listOf(shadow, picking, geometry, terrain, vegetation, water, transparent, particles, postProcess, selectionOutline, debug, ui)
}

/**
 * Master container for all rendering resources.
 *
 * This data class groups together all resources needed for rendering:
 * - Shaders: All shader programs
 * - FrameBuffer: Off-screen render target for FBO rendering
 * - PickingTexture: Render target for object picking
 * - Renderers: Renderer instances for different object types
 * - RenderPasses: Organized render passes for the pipeline
 * - ShadowMap: Depth texture for shadow mapping
 * - RenderGraph: Orchestrator for the rendering pipeline
 *
 * @param shaders All shader programs
 * @param frameBuffer The framebuffer for FBO rendering
 * @param pickingTexture The picking render target
 * @param renderers All renderer instances
 * @param renderPasses All render passes
 * @param shadowMap Optional cascaded (directional light) shadow map array
 * @param localShadowMap Optional spot/point light shadow map array
 * @param renderGraph The render graph for pass execution
 */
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
