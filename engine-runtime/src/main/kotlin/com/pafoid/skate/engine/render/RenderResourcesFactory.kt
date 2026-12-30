package com.pafoid.skate.engine.render

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.foliage.FoliageAssets
import com.pafoid.skate.engine.assets.foliage.FoliageImpostors
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.clouds.CloudShadow
import com.pafoid.skate.engine.render.clouds.CloudTextures
import com.pafoid.skate.engine.render.clouds.CloudTier
import com.pafoid.skate.engine.render.clouds.CloudView
import com.pafoid.skate.engine.render.graph.RenderGraphBuilder
import com.pafoid.skate.engine.render.lighting.EnvironmentProbe
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.material.TextureCompositor
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.preview.SkinnedPreviewViewport
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.render.renderer.GridRenderer
import com.pafoid.skate.engine.render.renderer.LightingUniformsLoader
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.render.renderer.Renderer2D
import com.pafoid.skate.engine.render.renderer.ShadowRenderer
import com.pafoid.skate.engine.render.renderer.SkyDomeRenderer
import com.pafoid.skate.engine.render.renderer.SplashRenderer
import com.pafoid.skate.engine.render.renderer.ThumbnailRenderer
import com.pafoid.skate.engine.render.renderer.passes.CloudCompositePass
import com.pafoid.skate.engine.render.renderer.passes.CloudMarchPass
import com.pafoid.skate.engine.render.renderer.passes.CloudShadowPass
import com.pafoid.skate.engine.render.renderer.passes.DebugPass
import com.pafoid.skate.engine.render.renderer.passes.GeometryPass
import com.pafoid.skate.engine.render.renderer.passes.NoShadowPass
import com.pafoid.skate.engine.render.renderer.passes.ParticlePass
import com.pafoid.skate.engine.render.renderer.passes.PickingPass
import com.pafoid.skate.engine.render.renderer.passes.PickingShaders
import com.pafoid.skate.engine.render.renderer.passes.PostProcessPass
import com.pafoid.skate.engine.render.renderer.passes.PresentedViewport
import com.pafoid.skate.engine.render.renderer.passes.SceneFrame
import com.pafoid.skate.engine.render.renderer.passes.SelectionOutlinePass
import com.pafoid.skate.engine.render.renderer.passes.ShadowPass
import com.pafoid.skate.engine.render.renderer.passes.SurfaceMarksPass
import com.pafoid.skate.engine.render.renderer.passes.TerrainPass
import com.pafoid.skate.engine.render.renderer.passes.TransparentPass
import com.pafoid.skate.engine.render.renderer.passes.UiPass
import com.pafoid.skate.engine.render.renderer.passes.VegetationPass
import com.pafoid.skate.engine.render.renderer.passes.WaterPass
import com.pafoid.skate.engine.render.renderer.passes.WorldTextPass
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.shader.ShaderFeature
import com.pafoid.skate.engine.render.shadow.ShadowFrame
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.terrain.RgbaImage
import com.pafoid.skate.engine.render.terrain.TerrainRenderer
import com.pafoid.skate.engine.render.terrain.TerrainScatterRenderer
import com.pafoid.skate.engine.render.terrain.deform.MeshTrailField
import com.pafoid.skate.engine.render.vegetation.ImpostorBaker
import com.pafoid.skate.engine.render.vegetation.VegetationRenderer
import com.pafoid.skate.engine.render.water.UnderwaterView
import com.pafoid.skate.engine.render.water.WaterRenderer

class RenderResourcesFactory(
    engine: Engine,
) {
    private val logger: LoggerService = engine.logger
    private val assetsManager: AssetsManager = engine.assetsManager
    private val cameraManager: CameraManager = engine.cameraManager

    private var useFbo: Boolean = true

    fun create(width: Int, height: Int, useFbo: Boolean = true): RenderResources {
        this.useFbo = useFbo

        logger.log("Creating framebuffer and picking texture...")
        val frameBuffer = FrameBuffer(width, height)
        frameBuffer.initialize()

        val pickingTexture = PickingTexture(width, height)

        logger.log("Loading shaders...")
        val shaders = loadShaders()

        logger.log("Creating renderer instances...")
        val renderers = createRenderers(shaders, assetsManager, frameBuffer)

        logger.log("Creating render passes...")
        val quality = ShadowSettings.quality
        val shadowMap = ShadowMap()
        shadowMap.ensure(quality.cascadeResolution, quality.cascadeCount)
        val localShadowMap = ShadowMap()
        logger.log("Shadow quality: $quality (cascades ${shadowMap.layers}x${shadowMap.resolution})")
        val renderPasses = createRenderPasses(
            shaders = shaders,
            renderers = renderers,
            frameBuffer = frameBuffer,
            pickingTexture = pickingTexture,
            shadowMap = shadowMap,
            localShadowMap = localShadowMap,
        )

        logger.log("Building render graph...")
        val renderGraph = RenderGraphBuilder()
            .apply { renderPasses.inExecutionOrder().forEach { addPass(it) } }
            .build()

        logger.log("Render resources initialization complete.")

        return RenderResources(
            shaders = shaders,
            frameBuffer = frameBuffer,
            pickingTexture = pickingTexture,
            renderers = renderers,
            renderPasses = renderPasses,
            renderGraph = renderGraph,
            shadowMap = shadowMap,
            localShadowMap = localShadowMap,
        )
    }

    private val imageDecoder = TextureLoader()

    /** Null when it can't be read. */
    private fun terrainImage(path: String): RgbaImage? = runCatching {
        val data = imageDecoder.decodeFromFile(assetsManager.paths.localPath(path))
        try {
            val bytes = ByteArray(data.width * data.height * 4)
            data.pixels.get(0, bytes)
            RgbaImage(data.width, data.height, bytes)
        } finally {
            imageDecoder.discard(data)
        }
    }.getOrNull()

    private fun loadShaders(): Shaders {
        return Shaders(
            default = assetsManager.getShader(Assets.Shaders.SHADER_3D_DEFAULT),
            debug = assetsManager.getShader(Assets.Shaders.DEBUG),
            batch = assetsManager.getShader(Assets.Shaders.SHADER_2D_BATCH),
            picking = assetsManager.getShader(Assets.Shaders.PICKING),
            picking3D = assetsManager.getShader(Assets.Shaders.PICKING_3D),
            skyDome = assetsManager.getShader(Assets.Shaders.SKY_DOME),
            shadow = assetsManager.getShader(Assets.Shaders.SHADOW),
            splash = assetsManager.getShader(Assets.Shaders.SPLASH),
        )
    }

    /**
     * The skinned preview has its own variant of the mesh shader, so its camera and studio light never reach the
     * scene's program.
     */
    private fun createRenderers(
        shaders: Shaders,
        assetsManager: AssetsManager,
        frameBuffer: FrameBuffer,
    ): Renderers {
        val vaoLoader = assetsManager.vaoLoader

        val skyDomeRenderer = SkyDomeRenderer(shaders.skyDome, vaoLoader)
        val debugRenderer = DebugRenderer(shaders.debug, cameraManager)
        val modelRenderer = ModelRenderer(debugRenderer, vaoLoader = vaoLoader)
        val shadowRenderer = ShadowRenderer(
            shaders.shadow,
            assetsManager.getShaderVariant(Assets.Shaders.SHADOW, setOf(ShaderFeature.ALPHA_TEST)),
            merger = modelRenderer.parts,
        )
        val splashViewport = PresentedViewport()
        val splashRenderer = SplashRenderer(
            vaoLoader = vaoLoader,
            shader = { shaders.splash },
            loadTexture = assetsManager::getTexture,
            onTarget = { draw ->
                val cmd = RhiContext.require().commandList()
                val target = if (useFbo) frameBuffer.target else null
                cmd.beginPass(target, viewport = splashViewport.of(frameBuffer, useFbo))
                try {
                    draw()
                } finally {
                    cmd.endPass()
                }
            },
            targetSize = { frameBuffer.width to frameBuffer.height },
        )
        splashRenderer.initialize()

        val thumbnailRenderer = ThumbnailRenderer(assetsManager, modelRenderer)

        return Renderers(
            skyDome = skyDomeRenderer,
            model = modelRenderer,
            shadow = shadowRenderer,
            splash = splashRenderer,
            debug = debugRenderer,
            thumbnail = thumbnailRenderer,
            skinnedPreview = SkinnedPreviewViewport(
                shader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.DEFAULT_3D, setOf(ShaderFeature.SKINNED)) },
                modelRenderer = modelRenderer,
            ),
        )
    }

    /** Shaders are resolved on use, so project overrides and hot reloads apply. */
    private fun createRenderPasses(
        shaders: Shaders,
        renderers: Renderers,
        frameBuffer: FrameBuffer,
        pickingTexture: PickingTexture,
        shadowMap: ShadowMap? = null,
        localShadowMap: ShadowMap? = null,
    ): RenderPasses {
        val renderer2D = Renderer2D()
        val lightingUniformsLoader = LightingUniformsLoader()

        renderer2D.bindShader(shaders.batch)

        val shadowFrame = ShadowFrame()
        val cloudShadow = CloudShadow()
        val sceneFrame = SceneFrame(
            lightingUniformsLoader = lightingUniformsLoader,
            shadowFrame = shadowFrame,
            cloudShadow = cloudShadow,
            environmentProbe = EnvironmentProbe(assetsManager.getShader(EngineDefaults.Shaders.IBL_CAPTURE)),
            textureCompositor = TextureCompositor({ assetsManager.getShader(EngineDefaults.Shaders.TEXTURE_COMPOSITE) }),
        )
        val postProcessConfig = PostProcessConfig.shared
        val waterRenderer = WaterRenderer(
            readText = { path -> assetsManager.readText(path)?.ifEmpty { null } },
            resolveTexture = assetsManager::getTexture,
        )
        sceneFrame.underwaterView = UnderwaterView(waterRenderer)
        val waterPass = WaterPass(
            shader = { assetsManager.getShader(EngineDefaults.Shaders.WATER) },
            pickingShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.WATER, setOf(ShaderFeature.PICKING)) },
            renderer = waterRenderer,
            frameBuffer = frameBuffer,
            sceneFrame = sceneFrame,
            cameraManager = cameraManager,
            ssrSteps = { postProcessConfig.ssrSteps },
            debugRenderer = renderers.debug,
            useFbo = useFbo,
            oceanShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.WATER, setOf(ShaderFeature.OCEAN)) },
            oceanPickingShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.WATER, setOf(ShaderFeature.OCEAN, ShaderFeature.PICKING)) },
        )

        val terrainPass = TerrainPass(
            shader = { assetsManager.getShader(EngineDefaults.Shaders.TERRAIN) },
            pickingShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.TERRAIN, setOf(ShaderFeature.PICKING)) },
            depthShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.TERRAIN, setOf(ShaderFeature.DEPTH_ONLY)) },
            renderer = TerrainRenderer(
                material = { path -> runCatching { assetsManager.readText(path)?.takeIf { it.isNotBlank() }?.let(MaterialAsset::fromJson) }.getOrNull() },
                decode = { path -> terrainImage(path) },
            ),
            frameBuffer = frameBuffer,
            sceneFrame = sceneFrame,
            cameraManager = cameraManager,
            useFbo = useFbo,
            scatter = TerrainScatterRenderer(
                modelRenderer = renderers.model,
                loadModel = { path -> assetsManager.loadModel(path) },
                loadMaterial = { path ->
                    assetsManager.readText(path)?.takeIf { it.isNotBlank() }?.let { MaterialAsset.fromJson(it).toMaterial(assetsManager::getTexture) }
                },
            ),
            scatterShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.DEFAULT_3D, setOf(ShaderFeature.INSTANCED)) },
            scatterPickingShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.PICKING_3D, setOf(ShaderFeature.INSTANCED)) },
            scatterShadowShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.SHADOW, setOf(ShaderFeature.INSTANCED)) },
        )
        renderers.shadow.sources += terrainPass.shadowCaster

        val vegetationPass = VegetationPass(
            shader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.DEFAULT_3D, setOf(ShaderFeature.INSTANCED, ShaderFeature.WIND)) },
            pickingShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.PICKING_3D, setOf(ShaderFeature.INSTANCED, ShaderFeature.WIND)) },
            shadowShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.SHADOW, setOf(ShaderFeature.INSTANCED, ShaderFeature.WIND)) },
            restShadowShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.SHADOW, setOf(ShaderFeature.INSTANCED)) },
            impostorShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.DEFAULT_3D, setOf(ShaderFeature.INSTANCED, ShaderFeature.IMPOSTOR)) },
            renderer = VegetationRenderer(
                modelRenderer = renderers.model,
                vaoLoader = { assetsManager.vaoLoader },
                loadType = { reference -> FoliageAssets.get(reference, assetsManager.paths) },
                typeVersion = { reference -> FoliageAssets.version(reference) },
                loadModel = { path -> assetsManager.loadModel(path) },
                loadMaterial = { path ->
                    assetsManager.readText(path)?.takeIf { it.isNotBlank() }?.let { MaterialAsset.fromJson(it).toMaterial(assetsManager::getTexture) }
                },
                loadTexture = { path -> assetsManager.getTexture(path) },
            ),
            frameBuffer = frameBuffer,
            sceneFrame = sceneFrame,
            cameraManager = cameraManager,
            useFbo = useFbo,
            windShadows = { VegetationPass.windShadows(postProcessConfig.quality) },
            grassDistance = { VegetationPass.grassDistance(postProcessConfig.quality) },
        )
        renderers.shadow.sources += vegetationPass.shadowCaster
        FoliageImpostors.baker = ImpostorBaker(
            modelRenderer = renderers.model,
            shader = { assetsManager.getShader(EngineDefaults.Shaders.IMPOSTOR_BAKE) },
            loadModel = { path -> assetsManager.loadModel(path) },
        )

        val worldTextPass = WorldTextPass(
            shader = { assetsManager.getShader(EngineDefaults.Shaders.WORLD_TEXT) },
            pickingShader = {
                assetsManager.getShaderVariant(EngineDefaults.Shaders.WORLD_TEXT, setOf(ShaderFeature.PICKING))
            },
            texts = renderer2D.worldText,
            frameBuffer = frameBuffer,
            sceneFrame = sceneFrame,
            cameraManager = cameraManager,
            useFbo = useFbo,
        )

        val pickingPass = PickingPass(
            pickingTexture = pickingTexture,
            shaders = PickingShaders(model = shaders.picking3D, sprite = shaders.picking),
            renderer2D = renderer2D,
            modelRenderer = renderers.model,
            cameraManager = cameraManager,
            extraPicking = { scene ->
                terrainPass.drawPicking(scene)
                vegetationPass.drawPicking(scene)
                worldTextPass.drawPicking(scene)
                waterPass.drawPicking(scene)
            },
        )

        val geometryPass = GeometryPass(
            defaultShader = shaders.default,
            batchShader = shaders.batch,
            modelRenderer = renderers.model,
            renderer2D = renderer2D,
            skyDomeRenderer = renderers.skyDome,
            frameBuffer = frameBuffer,
            sceneFrame = sceneFrame,
            useFbo = useFbo,
            cameraManager = cameraManager,
            materialShader = { reference -> assetsManager.materialShader(reference) },
        )
        val instancedMesh = setOf(ShaderFeature.INSTANCED)
        geometryPass.instancedShader = {
            assetsManager.getShaderVariant(EngineDefaults.Shaders.DEFAULT_3D, instancedMesh)
        }
        val trailedMesh = setOf(ShaderFeature.TRAILS)
        sceneFrame.meshTrails = MeshTrailField(program = { reference ->
            if (reference != null && assetsManager.materialShader(reference) != null) {
                assetsManager.materialShaderVariant(reference, ShaderFeature.TRAILS)
            } else {
                assetsManager.getShaderVariant(EngineDefaults.Shaders.DEFAULT_3D, trailedMesh)
            }
        })
        val presentedViewport = PresentedViewport()
        val bindPresentedTarget = {
            RhiContext.require().commandList()
                .beginPass(if (useFbo) frameBuffer.target else null, viewport = presentedViewport.of(frameBuffer, useFbo))
        }
        val endPresentedTarget = { RhiContext.require().commandList().endPass() }
        val debugPass = DebugPass(
            renderers.debug, cameraManager,
            bindTarget = bindPresentedTarget, targetHeight = { frameBuffer.height }, endTarget = endPresentedTarget,
            grid = GridRenderer(assetsManager.getShader(EngineDefaults.Shaders.EDITOR_GRID), cameraManager),
        )
        val uiPass = UiPass(
            renderer2D = renderer2D,
            batchShader = shaders.batch,
            bindTarget = bindPresentedTarget,
            targetSize = { frameBuffer.width to frameBuffer.height },
            endTarget = endPresentedTarget,
        )
        val particlePass = ParticlePass(
            shader = assetsManager.getShader(EngineDefaults.Shaders.PARTICLES),
            frameBuffer = frameBuffer,
            useFbo = useFbo,
            cameraManager = cameraManager,
            sceneFrame = sceneFrame,
            litShader = { assetsManager.getShaderVariant(EngineDefaults.Shaders.PARTICLES, setOf(ShaderFeature.LIT)) },
            texture = { path -> assetsManager.getTexture(path).rhi },
        )

        val postProcessPass = PostProcessPass(
            frameBuffer = frameBuffer,
            useFbo = useFbo,
            bloomShader = assetsManager.getShader(EngineDefaults.Shaders.POST_BLOOM),
            tonemapShader = assetsManager.getShader(EngineDefaults.Shaders.POST_TONEMAP),
            gammaShader = assetsManager.getShader(EngineDefaults.Shaders.POST_GAMMA),
            fxaaShader = assetsManager.getShader(EngineDefaults.Shaders.POST_FXAA),
            ssaoShader = assetsManager.getShader(EngineDefaults.Shaders.POST_SSAO),
            vaoLoader = assetsManager.vaoLoader,
            config = postProcessConfig,
        )

        val shadowPass = if (shadowMap != null && localShadowMap != null) {
            ShadowPass(
                shadowRenderer = renderers.shadow,
                cascadeMap = shadowMap,
                localMap = localShadowMap,
                cameraManager = cameraManager,
                frame = shadowFrame,
            )
        } else {
            NoShadowPass()
        }

        val cloudTextures = CloudTextures()
        val cloudView = CloudView(frameBuffer, cameraManager, useFbo)
        val cloudMarchPass = CloudMarchPass(
            shader = { assetsManager.getShader(EngineDefaults.Shaders.CLOUD_MARCH) },
            resolveShader = { assetsManager.getShader(EngineDefaults.Shaders.CLOUD_RESOLVE) },
            view = cloudView,
            textures = cloudTextures,
        ).apply {
            graphics = { postProcessConfig.quality }
            weatherTexture = { path -> assetsManager.getTexture(path).rhi }
        }

        return RenderPasses(
            picking = pickingPass,
            geometry = geometryPass,
            terrain = terrainPass,
            vegetation = vegetationPass,
            cloudMarch = cloudMarchPass,
            clouds = CloudCompositePass(
                shader = { assetsManager.getShader(EngineDefaults.Shaders.CLOUDS) },
                view = cloudView,
                textures = cloudTextures,
                march = cloudMarchPass,
                layerShader = { assetsManager.getShader(EngineDefaults.Shaders.CLOUD_COMPOSITE) },
            ).apply {
                graphics = { postProcessConfig.quality }
                weatherTexture = { path -> assetsManager.getTexture(path).rhi }
            },
            surfaceMarks = SurfaceMarksPass(
                skidShader = { assetsManager.getShader(EngineDefaults.Shaders.SURFACE_MARKS) },
                holeShader = { assetsManager.getShader(EngineDefaults.Shaders.SURFACE_HOLES) },
                holeTexture = { assetsManager.getBundledTexture(Assets.Classpath.BULLET_HOLES).rhi },
                frameBuffer = frameBuffer,
                sceneFrame = sceneFrame,
                cameraManager = cameraManager,
                useFbo = useFbo,
            ),
            worldText = worldTextPass,
            water = waterPass,
            transparent = TransparentPass(renderers.model, frameBuffer, sceneFrame, useFbo),
            sceneFrame = sceneFrame,
            debug = debugPass,
            shadow = shadowPass,
            cloudShadow = CloudShadowPass(
                shader = { tier ->
                    val features = if (tier == CloudTier.VOLUMETRIC) setOf(ShaderFeature.VOLUMETRIC) else emptySet()
                    assetsManager.getShaderVariant(EngineDefaults.Shaders.CLOUD_SHADOW, features)
                },
                cameraManager = cameraManager,
                march = cloudMarchPass,
                shadow = cloudShadow,
            ),
            postProcess = postProcessPass,
            ui = uiPass,
            particles = particlePass,
            selectionOutline = SelectionOutlinePass(
                maskShader = { assetsManager.getShader(EngineDefaults.Shaders.SELECTION_MASK) },
                outlineShader = { assetsManager.getShader(EngineDefaults.Shaders.SELECTION_OUTLINE) },
                modelRenderer = renderers.model,
                frameBuffer = frameBuffer,
                cameraManager = cameraManager,
                useFbo = useFbo,
                vaoLoader = assetsManager.vaoLoader,
            ),
        )
    }
}
