package com.pafoid.skate.templates

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.assetimport.osm.CityOptions
import com.pafoid.skate.editor.assetimport.osm.OsmSamples
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.project.EngineAssetCopier
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.game.samples.FeatureShowcase
import java.io.File

/**
 * The "Feature Showcase" template (TLG-05/TLG-08, EDT-59): a project whose only scene is the [FeatureShowcase]
 * regression scene, one labelled area per engine feature. Since EDT-59 it is no longer added to every new project.
 * See docs/samples.md.
 */
object FeatureShowcaseTemplate : ProjectTemplate {
    /** TLG-50: the city is shown at 1/40, so its flat layers are generated far enough apart to stay apart in the world. */
    val CITY_OPTIONS: CityOptions get() = CityOptions(layerStep = FeatureShowcase.CITY_LAYER_STEP.toDouble())

    const val ID = "feature-showcase"
    const val SCENE_NAME = FeatureShowcase.SCENE_NAME

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.STAR
    override val sceneNames = listOf(SCENE_NAME)
    override val pauseMenu = TemplatePauseMenu.SKATE
    override val ownFiles = listOf(
        "Assets/Scripts/${FeatureShowcase.SEED_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.INPUT_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.VEHICLE_SCRIPT}",
        "Assets/Scripts/${FeatureShowcase.PICKER_SCRIPT}",
        "Assets/${FeatureShowcase.TERRAIN_CRATE_PREFAB_FILE}",
        "Assets/${FeatureShowcase.PREFAB_FILE}",
        ProjectActionSet.DEFAULT_PATH,
    )

    override fun writeFiles(ctx: TemplateContext) {
        FeatureShowcase.writeScripts(ctx.assetsDir)
        FeatureShowcase.writeInputActions(ctx.projectDir)
        musicCopy(ctx.projectDir)?.let(FeatureShowcase::writeMusicSettings)
    }

    /**
     * TLG-26: the project's copy of the emitter's music, which `engine:` resolves to. Copy mode already made it;
     * reference mode copies just this file. Null when the engine has no music file.
     */
    private fun musicCopy(projectDir: File): File? {
        val logical = EngineDefaults.logicalPath(EngineDefaults.Sounds.MUSIC) ?: return null
        return EngineDefaultResolver { projectDir }.overrideFile(logical)
            ?: EngineAssetCopier().copy(projectDir, EngineDefaults.Sounds.MUSIC)
    }

    /**
     * TLG-42: the City area's city is generated from the engine's bundled MACBA tile (AST-53) into this project
     * (`Assets/Prefabs`, `Assets/Models/<city>/`, its materials and snapshot), with colliders for the project's physics
     * backend, with no network. The scene holds an instance of the generated prefab.
     */
    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> {
        // Rooted at the project, so the prefab and the instance store project-relative paths (AST-09)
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
        // INP-11: load the project actions FeatureShowcase.writeInputActions wrote.
        project.gameplaySettings.inputMappings.actionsPath = ProjectActionSet.DEFAULT_PATH
    }
}
