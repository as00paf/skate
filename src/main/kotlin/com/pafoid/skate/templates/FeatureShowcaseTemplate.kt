package com.pafoid.skate.templates

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.assetimport.osm.CityOptions
import com.pafoid.skate.editor.assetimport.osm.OsmSamples
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.project.EngineAssetCopier
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.net.online.BoardDisplay
import com.pafoid.skate.engine.net.online.BoardOrder
import com.pafoid.skate.engine.net.online.OnlineBoard
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.templates.showcase.ShowcaseCloth
import com.pafoid.skate.templates.showcase.ShowcaseSigns
import java.io.File

object FeatureShowcaseTemplate : ProjectTemplate {
    /** The city is shown at 1/40, so its flat layers are generated far enough apart to stay apart in the world. */
    val CITY_OPTIONS: CityOptions get() = CityOptions(layerStep = FeatureShowcase.CITY_LAYER_STEP.toDouble())

    const val ID = "feature-showcase"
    const val SCENE_NAME = FeatureShowcase.SCENE_NAME

    /** Its scenarios' resource folder ([TemplateScenarios]): one per area in `areas/`, image shots in `shots/`. */
    const val SCENARIOS = "showcase"

    /**
     * Every showcase project has this seed (others get a random one), so its procedural island and scatter come out the
     * same and the shots in its scenarios match their baselines in any new showcase.
     */
    const val RANDOM_SEED = 1_066_973_973L

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.STAR
    override val sceneNames = listOf(SCENE_NAME)
    override val screens = FeatureShowcase.SCREENS
    override val pauseMenu = TemplatePauseMenu.SKATE

    /**
     * Top centre, between the area list (right edge at 580) and the toolbar's labels (540 from the right): the corners
     * hold the toolbar, the widgets and the minimap. The gap is centred 20 right of the middle and is only 542 wide at
     * 4:3, so the panel is drawn at 0.62 scale (521 wide).
     */
    override val instructions = TemplateInstructions(
        "Visit the labelled areas, one per engine feature",
        "Visitez les zones, une par fonctionnalité du moteur",
        listOf(
            InstructionLine("areas", emptyList(), "fly to an area", "aller à une zone", "Area list (click)", "Liste des zones (clic)"),
        ) + Instructions.FREE_FLY + listOf(
            InstructionLine("drive", listOf(FeatureShowcase.DRIVE_ACTION, FeatureShowcase.STEER_ACTION), "drive the car", "conduire la voiture"),
            InstructionLine("brake", listOf(FeatureShowcase.BRAKE_ACTION), "brake the car", "freiner la voiture"),
            InstructionLine("coop", listOf(FeatureShowcase.COOP_X_ACTION, FeatureShowcase.COOP_Y_ACTION),
                "co-op: your cube", "coop : votre cube"),
        ),
        anchorX = 0.5f, anchorY = 0f, offsetX = 20f, offsetY = 140f, scale = 0.62f,
    )
    override val ownFiles = listOf(
        "Assets/Scripts/${FeatureShowcase.SEED_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.INPUT_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.VEHICLE_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.PICKER_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.HUD_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.CONTACTS_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.COOP_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.RATIOS_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.ONLINE_SCRIPT}",
        "Assets/Data/${AchievementSet.FILE_NAME}",
        "Assets/Scripts/${FeatureShowcase.ACHIEVEMENTS_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.STATS_SCRIPT}",
        "Assets/Data/${QuestSet.FILE_NAME}",
        "Assets/Scripts/${FeatureShowcase.QUESTS_SCRIPT}",
        "Assets/Data/${FeatureShowcase.CURRENCIES_FILE}",
        "Assets/Data/${FeatureShowcase.SHOPS_FILE}",
        "Assets/Scripts/${FeatureShowcase.CURRENCY_SCRIPT}",
        "Assets/Scripts/${ShowcaseSigns.SCRIPT}",
        "Assets/${FeatureShowcase.TERRAIN_CRATE_PREFAB_FILE}",
        "Assets/${FeatureShowcase.PREFAB_FILE}",
        ProjectActionSet.DEFAULT_PATH,
    ) + WeaponSamples.OWNED_FILES + ShowcaseCloth.OWNED_FILES + FeatureShowcase.CODE_FILES.map { "$CODE_DIR/$it" }

    override fun writeFiles(ctx: TemplateContext) {
        FeatureShowcase.writeScripts(ctx.assetsDir)
        WeaponSamples.writeFiles(ctx.projectDir)
        ShowcaseCloth.writeFiles(ctx.projectDir)
        FeatureShowcase.writeInputActions(ctx.projectDir)
        FeatureShowcase.writeCode(ctx.projectDir)
        TemplateScenarios.write(SCENARIOS, ctx.projectDir)
        musicCopy(ctx.projectDir)?.let(FeatureShowcase::writeMusicSettings)
    }

    /**
     * The project's copy of the emitter's music, which `engine:` resolves to. Copy mode already made it; reference
     * mode copies just this file. Null when the engine has no music file.
     */
    private fun musicCopy(projectDir: File): File? {
        val logical = EngineDefaults.logicalPath(EngineDefaults.Sounds.MUSIC) ?: return null
        return EngineDefaultResolver { projectDir }.overrideFile(logical)
            ?: EngineAssetCopier().copy(projectDir, EngineDefaults.Sounds.MUSIC)
    }

    /** The city is generated from the engine's bundled tile, so no network is needed. */
    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> {
        // Rooted at the project, so the prefab and the instance store project-relative paths
        val serializer = Serializer(AssetPaths().apply { projectRoot = ctx.projectDir })
        val sample = OsmSamples.BARCELONA_MACBA
        val result = CityGenerator(ctx.projectDir, serializer).generateSample(sample, ctx.settings.physicsBackend, CITY_OPTIONS)
        val service = PrefabService(serializer)
        val city = service.instantiate(result.prefab)
        val scene = FeatureShowcase.populate(Scene(SCENE_NAME), prefabs, FeatureShowcase.City(city, sample.name, CityGenerator.ATTRIBUTION))
        // The showcase renamed, placed and scaled the instance: keep those as its overrides, or reopening the scene
        // refreshes the instance from the prefab and undoes them.
        city.getComponent<PrefabInstance>()?.overrides?.putAll(service.liveOverrides(city, result.prefab))
        return listOf(scene)
    }

    override fun configure(project: Project) {
        project.description = "One labelled area per engine feature; manual regression suite"
        project.randomSeed = RANDOM_SEED
        project.gameplaySettings.inputMappings.actionsPath = ProjectActionSet.DEFAULT_PATH
        // The Online station: clients send Run to the host each step; the race's board is declared (local without a
        // service URL, so the showcase needs no service).
        project.network = project.network.copy(netActions = listOf(FeatureShowcase.ONLINE_RUN_ACTION))
        project.online = project.online.copy(leaderboards = listOf(ONLINE_BOARD))
    }

    /** Race times: lower is better, 1 s to 10 min. */
    val ONLINE_BOARD = OnlineBoard(
        FeatureShowcase.ONLINE_BOARD, BoardOrder.ASCENDING, minScore = 1_000, maxScore = 600_000,
        display = BoardDisplay.TIME_MS,
    )
}
