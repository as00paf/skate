package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.MaterialType
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.engine.ecs.components.StreamingFocus
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.TerrainStreaming
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.focusTargetLookingAt
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.procedural.FractalKind
import com.pafoid.skate.engine.procedural.NoiseSettings
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.BiomeClimate
import com.pafoid.skate.engine.terrain.BiomePresets
import com.pafoid.skate.engine.terrain.CurvePoint
import com.pafoid.skate.engine.terrain.FalloffShape
import com.pafoid.skate.engine.terrain.LayerRule
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.StampFootprint
import com.pafoid.skate.engine.terrain.StampMode
import com.pafoid.skate.engine.terrain.TerrainRecipe
import com.pafoid.skate.engine.terrain.TerrainStamp
import com.pafoid.skate.engine.terrain.TerrainStep
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File

object BigIslandTemplate : ProjectTemplate {
    const val ID = "big-island"
    const val SCENE_NAME = "BigIsland"
    const val TERRAIN = "Island"
    const val CAMERA = "Camera"
    const val OCEAN = "Ocean"
    const val SEA_LEVEL = 0f
    const val RANDOM_SEED = 110_866L
    const val FAR_PLANE = 4000f

    const val TERRAIN_SIZE = 4096f
    const val HEIGHT_SCALE = 180f

    const val PLATEAU_X = 0f
    const val PLATEAU_Z = 1000f
    const val PLATEAU_HEIGHT = 12f

    const val PLAIN_RADIUS = 250f
    const val PLAIN_LOW = 3f
    const val PLAIN_HIGH = 8f

    const val FLY_SPEED = 15f
    const val FLY_FAST_MULTIPLIER = 4f
    const val FLY_SPEED_FAST = FLY_SPEED * FLY_FAST_MULTIPLIER

    const val CRATE = "BreakableCrate"
    const val CRATE_PREFAB_ID = "bigisland.crate"
    const val CRATE_PREFAB = "Assets/Prefabs/$CRATE.prefab"
    const val SMASHED_CRATE = "SmashedCrate"
    const val SMASHED_CRATE_PREFAB_ID = "bigisland.smashedCrate"
    const val SMASHED_CRATE_PREFAB = "Assets/Prefabs/$SMASHED_CRATE.prefab"
    const val CRATE_GROUND = "CrateGround"
    const val CRATE_RULE = "breakableCrates"
    const val CRATE_SIZE = 1f
    const val CRATES_PER_BIOME = 16
    const val BEACH_HEIGHT = 2.5f
    const val ROUND_TREES = "roundTrees"
    const val PINES = "pines"
    const val TREE_LINE = PLATEAU_HEIGHT - 1f

    const val CONTROLLER = "IslandController"
    const val SCRIPT_FILE = "bigisland.kts"
    const val SCRIPT_RESOURCE = "/templates/bigisland/bigisland.kts"
    const val SAVE_SLOT = "bigisland"
    const val STATUS_TEXT = "StatusText"
    const val MESSAGE_TEXT = "MessageText"

    const val BREAK_ACTION = "bigisland.break"
    const val THROW_ACTION = "bigisland.throw"
    const val SAVE_ACTION = "bigisland.save"
    const val LOAD_ACTION = "bigisland.load"
    private const val KEY_F6 = 295
    private const val KEY_F9 = 298

    val PARK: List<Triple<PrefabType, Float, Float>> = listOf(
        Triple(PrefabType.KICKER, -12f, 0f),
        Triple(PrefabType.FUNBOX, 0f, 0f),
        Triple(PrefabType.GRIND_BOX, 12f, 0f),
        Triple(PrefabType.RAIL, -6f, -10f),
        Triple(PrefabType.MANUAL_PAD, 6f, -10f),
        Triple(PrefabType.QUARTER_PIPE, 0f, -22f),
    )

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.SUN
    override val sceneNames = listOf(SCENE_NAME)
    override val pauseMenu = TemplatePauseMenu(
        setOf(PauseMenu.RESTART, PauseMenu.LANGUAGE), setOf(FrameRateOption.OPTION_ID),
    )

    override val instructions = TemplateInstructions(
        "Test a large world: terrain streaming, scatter and ocean",
        "Testez un grand monde : terrain chargé par blocs, dispersion, océan",
        Instructions.FREE_FLY + listOf(
            InstructionLine("break", listOf(BREAK_ACTION), "break the aimed crate", "casser la caisse visée"),
            InstructionLine("throw", listOf(THROW_ACTION), "throw the aimed crate", "lancer la caisse visée"),
            InstructionLine("save", listOf(SAVE_ACTION), "save the game", "sauvegarder la partie"),
            InstructionLine("load", listOf(LOAD_ACTION), "load the save", "charger la sauvegarde"),
        ),
        scale = 0.85f,
    )
    override val ownFiles = listOf("Assets/Scripts/$SCRIPT_FILE", CRATE_PREFAB, SMASHED_CRATE_PREFAB, ProjectActionSet.DEFAULT_PATH) +
        FpsArenaModels.CRATE_PATHS

    override val inputActions = ProjectActionSet(
        actions = listOf(
            buttonAction(BREAK_ACTION, "Break crate", "Big Island", listOf('B'.code), listOf(GamepadConstants.BUTTON_X)),
            buttonAction(THROW_ACTION, "Throw crate", "Big Island", listOf('T'.code), listOf(GamepadConstants.BUTTON_Y)),
            buttonAction(SAVE_ACTION, "Save game", "Big Island", listOf(KEY_F6), listOf(GamepadConstants.BUTTON_DPAD_LEFT)),
            buttonAction(LOAD_ACTION, "Load game", "Big Island", listOf(KEY_F9), listOf(GamepadConstants.BUTTON_DPAD_RIGHT)),
        ),
    )

    private val strings = mapOf(
        "bigisland.crosshair" to TemplateText("+", "+"),
        "bigisland.aim.none" to TemplateText("Aim at a crate on the plateau", "Visez une caisse sur le plateau"),
        "bigisland.aim.crate" to TemplateText(
            "Crate %s m away:  {action:$BREAK_ACTION} break,  {action:$THROW_ACTION} throw",
            "Caisse à %s m :  {action:$BREAK_ACTION} casser,  {action:$THROW_ACTION} lancer",
        ),
        "bigisland.broken" to TemplateText("Crate broken", "Caisse cassée"),
        "bigisland.thrown" to TemplateText("Crate thrown", "Caisse lancée"),
        "bigisland.saved" to TemplateText(
            "Game saved ({action:$LOAD_ACTION} loads it)",
            "Partie sauvegardée ({action:$LOAD_ACTION} pour la charger)",
        ),
        "bigisland.loaded" to TemplateText("Game loaded", "Partie chargée"),
        "bigisland.nosave" to TemplateText(
            "No save yet: press {action:$SAVE_ACTION} first",
            "Aucune sauvegarde : appuyez d'abord sur {action:$SAVE_ACTION}",
        ),
    )

    override fun writeFiles(ctx: TemplateContext) {
        val scripts = File(ctx.assetsDir, "Scripts").also { it.mkdirs() }
        val input = BigIslandTemplate::class.java.getResourceAsStream(SCRIPT_RESOURCE) ?: error("Missing resource $SCRIPT_RESOURCE")
        input.use { source -> File(scripts, SCRIPT_FILE).outputStream().use { source.copyTo(it) } }
        val serializer = Serializer(AssetPaths().apply { projectRoot = ctx.projectDir })
        FpsArenaModels.writeCrate(ctx.assetsDir)
        val assets = ctx.assetsDir.absolutePath + File.separator
        File(ctx.assetsDir, "Prefabs").mkdirs()
        val service = PrefabService(serializer)
        val store = PrefabStore(serializer)
        store.save(service.createAsset(CRATE_PREFAB_ID, crate(assets)), File(ctx.projectDir, CRATE_PREFAB))
        val smashed = service.createAsset(SMASHED_CRATE_PREFAB_ID, smashedCrate(FpsArenaProps(assets)))
        store.save(smashed, File(ctx.projectDir, SMASHED_CRATE_PREFAB))
        TemplateStrings.write(ctx.assetsDir, strings)
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> =
        listOf(island(prefabs, File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").absolutePath))

    override fun configure(project: Project) {
        project.randomSeed = RANDOM_SEED
        project.description = "Large-world sample: a 4 km streamed island with a skatepark plateau"
    }

    fun startView() = focusTargetLookingAt("start", Vector3f(PLATEAU_X + 8f, PLATEAU_HEIGHT + 5f, PLATEAU_Z + 44f),
        Vector3f(PLATEAU_X + 0.4f, PLATEAU_HEIGHT + CRATE_SIZE / 2f, PLATEAU_Z + 24.4f))

    private fun crate(assetsPrefix: String): GameObject = GameObject(CRATE).addComponent(Transform()).also { root ->
        root.addChild(GameObject("Box").addComponent(Transform(Vector3f(0f, CRATE_SIZE / 2f, 0f), Vector3f(CRATE_SIZE / 2f)))
            .addComponent(FpsArenaModels.crateLook(assetsPrefix)))
    }

    private fun smashedCrate(props: FpsArenaProps): GameObject = props.crate(SMASHED_CRATE, Vector3f()).also {
        it.requireComponent<DestructibleComponent>().apply {
            integrity = 1f
            impactThreshold = 0f
        }
        it.addChild(GameObject("Anvil").addComponent(Transform(Vector3f(0f, -1f, 0f)))
            .addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(Vector3f(1f, 0.02f, 1f))))
    }

    fun crateRule(biome: Int) = ScatterRule(
        id = "$CRATE_RULE$biome", prefab = CRATE_PREFAB, densityPer100m2 = 0.05f,
        minHeight = PLATEAU_HEIGHT - 0.3f, maxHeight = PLATEAU_HEIGHT + 0.3f, maxSlope = 0.5f, minSpacing = 4f,
        avoidStamps = false, maxEntities = CRATES_PER_BIOME,
    )

    private fun treeRule(id: String, type: String, density: Float) = ScatterRule(
        id = id, foliageType = type, densityPer100m2 = density, minHeight = BEACH_HEIGHT + 0.5f, maxHeight = TREE_LINE,
        maxSlope = 25f, minSpacing = 6f, scaleMin = 1.5f, scaleMax = 2.8f, avoidStamps = false,
    )

    fun trees(biome: Int, round: Float, pines: Float) = listOf(
        treeRule("$ROUND_TREES$biome", EngineDefaults.Foliage.TREE_ROUND, round),
        treeRule("$PINES$biome", EngineDefaults.Foliage.TREE_PINE, pines),
    )

    fun recipe() = TerrainRecipe(listOf(
        TerrainStep.DomainWarp("warp", NoiseSettings(frequency = 0.0008f, octaves = 2), strength = 300f),
        TerrainStep.Noise("dome", amplitude = 0f, offset = 1f),
        TerrainStep.Noise("ridges", NoiseSettings(fractal = FractalKind.RIDGED, frequency = 0.0025f, octaves = 3), amplitude = 0.3f, offset = -0.15f),
        TerrainStep.Falloff(FalloffShape.ISLAND, inner = 0f, outer = 0.75f, floor = 0f),
        TerrainStep.Noise("land", NoiseSettings(frequency = 0.0005f, octaves = 4), amplitude = 0.3f),
        TerrainStep.Noise("hills", NoiseSettings(frequency = 0.003f, octaves = 2), amplitude = 0.03f),
        TerrainStep.Falloff(FalloffShape.ISLAND, inner = 0.6f, outer = 0.95f, floor = -0.3f),
        TerrainStep.Curve(listOf(
            CurvePoint(-0.3f, -0.3f), CurvePoint(0f, 0f), CurvePoint(0.08f, 0.02f), CurvePoint(0.35f, 0.08f),
            CurvePoint(0.6f, 0.3f), CurvePoint(1.2f, 1f),
        )),
        TerrainStep.Clamp(-0.3f, 1f),
    ))

    fun biomes(): MutableList<Biome> {
        val beach = LayerRule(BiomePresets.SAND, maxHeight = BEACH_HEIGHT, blendHeight = 2f, maxSlope = 30f, weight = 3f)
        val cliffs = { from: Float -> LayerRule(BiomePresets.ROCK, minSlope = from, blendSlope = 8f) }
        val rocks = ScatterRule(id = "rocks", model = BiomePresets.ROCK_MODEL, material = BiomePresets.ROCK_MATERIAL, densityPer100m2 = 0.15f,
            minSpacing = 8f, scaleMin = 0.3f, scaleMax = 0.9f, maxSlope = 30f, minHeight = BEACH_HEIGHT, collider = true, alignToNormal = 0.6f)
        return mutableListOf(
            Biome("Meadow", listOf(0.3f, 0.8f, 0.2f), listOf(LayerRule(BiomePresets.GRASS, maxSlope = 34f, blendSlope = 8f), cliffs(34f), beach),
                scatter = listOf(rocks) + trees(0, round = 0.2f, pines = 0.1f)),
            Biome("Dry scrub", listOf(0.8f, 0.7f, 0.3f), listOf(
                LayerRule(BiomePresets.GRASS, maxSlope = 32f, blendSlope = 8f),
                LayerRule(BiomePresets.SAND, maxSlope = 32f, blendSlope = 8f, weight = 0.6f),
                cliffs(32f), beach,
            ), scatter = listOf(rocks) + trees(1, round = 0.1f, pines = 0.05f)),
            Biome("Highland", listOf(0.55f, 0.55f, 0.6f), listOf(
                LayerRule(BiomePresets.GRASS, maxSlope = 30f, blendSlope = 8f, maxHeight = 120f, blendHeight = 25f),
                LayerRule(BiomePresets.ROCK, minHeight = 120f, blendHeight = 25f),
                cliffs(30f),
                LayerRule(BiomePresets.SNOW, minHeight = 150f, blendHeight = 10f, maxSlope = 35f, blendSlope = 8f, weight = 2f),
            ), scatter = listOf(rocks.copy(id = "boulders", densityPer100m2 = 0.2f, scaleMin = 0.8f, scaleMax = 2f, maxSlope = 45f, alignToNormal = 0.8f)) +
                trees(2, round = 0.05f, pines = 0.25f)),
        )
    }

    fun climate() = BiomeClimate(
        temperature = NoiseSettings(frequency = 0.0006f, octaves = 2, amplitude = 0.3f, bias = 0.35f),
        moisture = NoiseSettings(frequency = 0.0008f, octaves = 2),
        lapseRate = 0.008f,
        grid = listOf(
            2, 1, 1,
            2, 0, 1,
            2, 0, 0,
        ),
    )

    fun terrain() = TerrainComponent(
        sizeMetres = TERRAIN_SIZE,
        sampleSpacing = 2f,
        heightScaleMetres = HEIGHT_SCALE,
        chunkQuads = 64,
        recipe = recipe(),
        stamps = mutableListOf(
            TerrainStamp(StampFootprint.CIRCLE, PLATEAU_X, PLAIN_HIGH, PLATEAU_Z, radius = PLAIN_RADIUS, mode = StampMode.LOWER_TO, falloff = 350f),
            TerrainStamp(StampFootprint.CIRCLE, PLATEAU_X, PLAIN_LOW, PLATEAU_Z, radius = PLAIN_RADIUS, mode = StampMode.RAISE_TO, falloff = 250f, priority = 1),
            TerrainStamp(x = PLATEAU_X, y = PLATEAU_HEIGHT, z = PLATEAU_Z, width = 160f, depth = 120f, falloff = 60f, priority = 10),
        ),
        biomes = biomes(),
        climate = climate(),
        streaming = TerrainStreaming.ON,
        seedName = "terrain/big-island",
    )

    fun island(prefabs: PrefabsGenerator, scriptPath: String? = null): Scene {
        val scene = Scene(SCENE_NAME)
        scene.addComponent(EnvironmentComponent(skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI), renderFog = false,
            streamingStatsOverlay = true))
            .addComponent(ScenePhysicsComponent())
        scene.addChild(SceneSun.create())
        val view = startView()
        scene.addChild(
            GameObject(CAMERA).addComponent(CameraComponent(isDefault = true, farPlane = FAR_PLANE))
                .addComponent(Transform(view.position, rotation = view.rotation))
                .addComponent(FreeFlyCameraComponent(speed = FLY_SPEED, fastMultiplier = FLY_FAST_MULTIPLIER))
        )
        val terrain = terrain().apply {
            val withCrates = biomes.mapIndexed { i, biome -> biome.copy(scatter = biome.scatter + crateRule(i)) }
            biomes.clear()
            biomes.addAll(withCrates)
        }
        scene.addChild(GameObject(TERRAIN).addComponent(Transform()).addComponent(terrain))
        scene.addChild(GameObject(OCEAN).addComponent(Transform())
            .addComponent(OceanComponent(seaLevel = SEA_LEVEL, shoreMask = ShoreMask.AUTO)))
        PARK.forEachIndexed { i, (type, x, z) ->
            val material = if (type == PrefabType.RAIL) null else listOf(MaterialType.CONCRETE, MaterialType.WOOD_LIGHT)[i % 2]
            scene.addChild(prefabs.spawn(type, Vector3f(PLATEAU_X + x, PLATEAU_HEIGHT, PLATEAU_Z + z), material)
                .apply { name = "Park_${type.name.lowercase()}" })
        }
        scene.addChild(GameObject(CRATE_GROUND).addComponent(Transform()).addComponent(StreamingFocus(radiusScale = 0.1f))
            .also { it.isEnabled = false })
        scene.addChild(hud())
        if (scriptPath != null) scene.addChild(GameObject(CONTROLLER).addComponent(ScriptComponent(scriptPath)))
        return scene
    }

    private fun text(
        name: String, key: String, y: Float, size: Float, color: Vector4f = Vector4f(1f), anchorY: Float = 0f, visible: Boolean = true,
    ) = GameObject(name)
            .addComponent(UIElementComponent(visible = visible).placed(0.5f, anchorY, 0f, y, 1400f, size * 1.4f))
            .addComponent(UITextComponent(key, emptyList(), color, size, alignX = 0.5f))

    private fun hud() = GameObject("Hud").addComponent(UICanvasComponent()).also {
        it.addChild(text("Crosshair", "bigisland.crosshair", 0f, 40f, anchorY = 0.5f))
        it.addChild(text(STATUS_TEXT, "bigisland.aim.none", 50f, 30f, Vector4f(1f, 0.95f, 0.7f, 1f), anchorY = 0.5f))
        it.addChild(text(MESSAGE_TEXT, "bigisland.saved", 120f, 40f, Vector4f(0.5f, 1f, 0.6f, 1f), visible = false))
    }
}
