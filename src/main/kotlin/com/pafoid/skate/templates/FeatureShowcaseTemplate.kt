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
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.net.online.BoardDisplay
import com.pafoid.skate.engine.net.online.BoardOrder
import com.pafoid.skate.engine.net.online.OnlineBoard
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.scripting.modules.CODE_DIR
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.templates.showcase.ShowcaseBoards
import com.pafoid.skate.templates.showcase.ShowcaseCloth
import com.pafoid.skate.templates.showcase.ShowcaseClouds
import com.pafoid.skate.templates.showcase.ShowcaseReplay
import com.pafoid.skate.templates.showcase.ShowcaseSettings
import com.pafoid.skate.templates.showcase.ShowcaseSigns
import com.pafoid.skate.templates.showcase.ShowcaseSkills
import java.io.File

object FeatureShowcaseTemplate : ProjectTemplate {
    val CITY_OPTIONS: CityOptions get() = CityOptions(layerStep = FeatureShowcase.CITY_LAYER_STEP.toDouble())

    const val ID = "feature-showcase"
    const val SCENE_NAME = FeatureShowcase.SCENE_NAME

    const val SCENARIOS = "showcase"

    const val RANDOM_SEED = 1_066_973_973L

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.STAR
    override val sceneNames = listOf(SCENE_NAME)
    override val screens = FeatureShowcase.SCREENS
    override val pauseMenu = TemplatePauseMenu.SKATE

    override val instructions = TemplateInstructions(
        "Visit the labelled areas, one per engine feature",
        "Visitez les zones, une par fonctionnalité du moteur",
        listOf(
            InstructionLine(
                "areas", emptyList(), "fly to an area", "aller à une zone",
                "Area list (click)", "Liste des zones (clic)",
                InstructionLine.GamepadText("D-pad, then A   fly to an area", "Croix, puis A   aller à une zone"),
            ),
        ) + Instructions.FREE_FLY + listOf(
            InstructionLine(
                "drive", listOf(FeatureShowcase.DRIVE_ACTION, FeatureShowcase.STEER_ACTION),
                "drive the car", "conduire la voiture",
            ),
            InstructionLine("brake", listOf(FeatureShowcase.BRAKE_ACTION), "brake the car", "freiner la voiture"),
            InstructionLine("coop", emptyList(), "co-op: your cube", "coop : votre cube", "D-pad", "Croix"),
            InstructionLine("settings", listOf(ShowcaseSettings.OPEN_ACTION), "settings screen", "écran de réglages"),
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
        "Assets/Data/${SkillSet.FILE_NAME}",
        "Assets/Scripts/${ShowcaseSkills.SCRIPT}",
        "Assets/Scripts/${ShowcaseSigns.SCRIPT}",
        "Assets/Scripts/${ShowcaseBoards.SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.PANELS_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.CHARGE_SCRIPT}",
        "Assets/Scripts/${ShowcaseSettings.SCRIPT}",
        "Assets/Scripts/${ShowcaseClouds.SCRIPT}",
        "Assets/Scripts/${ShowcaseReplay.SCRIPT}",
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

    private fun musicCopy(projectDir: File): File? {
        val logical = EngineDefaults.logicalPath(EngineDefaults.Sounds.MUSIC) ?: return null
        return EngineDefaultResolver { projectDir }.overrideFile(logical)
            ?: EngineAssetCopier().copy(projectDir, EngineDefaults.Sounds.MUSIC)
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> {
        val serializer = Serializer(AssetPaths().apply { projectRoot = ctx.projectDir })
        val sample = OsmSamples.BARCELONA_MACBA
        val result = CityGenerator(ctx.projectDir, serializer).generateSample(sample, ctx.settings.physicsBackend, CITY_OPTIONS)
        val service = PrefabService(serializer)
        val city = service.instantiate(result.prefab)
        val scene = FeatureShowcase.populate(Scene(SCENE_NAME), prefabs, FeatureShowcase.City(city, sample.name, CityGenerator.ATTRIBUTION))
        city.getComponent<PrefabInstance>()?.overrides?.putAll(service.liveOverrides(city, result.prefab))
        return listOf(scene)
    }

    override fun configure(project: Project) {
        project.description = "One labelled area per engine feature; manual regression suite"
        project.randomSeed = RANDOM_SEED
        project.gameplaySettings.inputMappings.actionsPath = ProjectActionSet.DEFAULT_PATH
        project.network = project.network.copy(netActions = listOf(FeatureShowcase.ONLINE_RUN_ACTION))
        project.online = project.online.copy(leaderboards = listOf(ONLINE_BOARD))
    }

    val ONLINE_BOARD = OnlineBoard(
        FeatureShowcase.ONLINE_BOARD, BoardOrder.ASCENDING, minScore = 1_000, maxScore = 600_000,
        display = BoardDisplay.TIME_MS,
    )
}
