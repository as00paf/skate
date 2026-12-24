package com.pafoid.skate.engine.project

import com.pafoid.skate.engine.assets.cpumesh.CpuMeshSource
import com.pafoid.skate.engine.assets.cpumesh.ModelCpuMeshes
import com.pafoid.skate.engine.assets.fracture.FractureAssetSource
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.save.defaultSaveDirectory
import com.pafoid.skate.engine.assets.surface.ProjectSurfaces
import com.pafoid.skate.engine.assets.terrain.TerrainAssetSource
import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.SceneSource
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetSettings
import com.pafoid.skate.engine.net.online.OnlineConfig
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.CollisionMeshSource
import com.pafoid.skate.engine.physics3d.CollisionMeshes
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.SolverIterations
import com.pafoid.skate.engine.platform.PlatformSettings
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessProfile
import com.pafoid.skate.engine.ui.ProjectStrings
import com.pafoid.skate.engine.utils.Atlas
import kotlinx.serialization.SerializationException

/** The pack's scene paths (`Assets/Scenes/Level.scene`). */
fun packedScenePaths(atlas: Atlas): List<String> =
    FileType.SCENE.extensions.flatMap { atlas[it].orEmpty() }.map { it.path }

/** The pack's scenes by file name (`Level` for `Assets/Scenes/Level.scene`), which is the scene's name. */
class PackedScenes(scenePaths: List<String>, private val load: (path: String) -> Scene?) : SceneSource {
    private val byName = scenePaths.associateBy { path ->
        path.replace('\\', '/').substringAfterLast('/').substringBeforeLast('.')
    }

    override fun has(name: String) = name in byName

    override fun load(name: String): Scene? = byName[name]?.let(load)
}

/** The part of opening a project the editor and the exported game share, so the game needs no `ProjectManager`. */
class ProjectRuntime(
    private val engine: Engine,
    /** Tests pass their own. */
    private val postProcessConfig: PostProcessConfig = PostProcessConfig.shared,
) {
    private val assetPaths get() = engine.serializer.assetPaths

    /** False when the default scene is missing. */
    fun openPacked(project: Project, pack: PackSource, assetAtlas: Atlas, headerSize: Int): Boolean {
        apply(project, packed = true)
        return openPackedScene(project, pack, assetAtlas, headerSize)
    }

    /** References resolve in the project folder, or stay relative when [packed]. */
    fun apply(project: Project, packed: Boolean) {
        postProcessConfig.projectDefaults = project.postProcess
        Physics3DFactory.defaultBackend = project.physicsBackend
        Physics3DFactory.solverIterations = project.physicsSolverIterations
        Physics3DFactory.collisionLayers = project.collisionLayers
        NetSettings.config = project.network
        PlatformSettings.steam = project.steam
        OnlineConfig.settings = project.online
        OnlineConfig.dataDirectory = defaultSaveDirectory(project.name).parentFile
        engine.replayOptions = project.replay.normalized()
        engine.openGameSaves(project.name)
        engine.random.reseed(resolveSeed(project.randomSeed))
        assetPaths.projectRoot = if (packed) null else project.getProjectDirectory().absoluteFile
        if (!packed) ProjectStrings.load(engine.gameStrings, project.getProjectDirectory())
        loadAchievements()
        loadSkills()
        loadQuests()
        warnAboutUnknownQuests(engine)
        loadCurrencies()
        loadWeapons()
        engine.systemManager.getSystem<InputSystem>()?.mappings = project.gameplaySettings.inputMappings
    }

    private fun loadAchievements() {
        val text = assetPaths.readText(ProjectLayout.assetPath("Data/${AchievementSet.FILE_NAME}"))
        if (text == null) {
            engine.achievements.define(AchievementSet())
            return
        }
        try {
            engine.achievements.define(AchievementSet.decode(text))
        } catch (e: SerializationException) {
            engine.logger.log("Could not read ${AchievementSet.FILE_NAME}: ${e.message}", LogLevel.WARN)
        }
    }

    private fun loadCurrencies() {
        val currencies = assetPaths.readText(ProjectLayout.assetPath("Data/game.${CurrencySet.EXTENSION}"))
        val shops = assetPaths.readText(ProjectLayout.assetPath("Data/game.${ShopSet.EXTENSION}"))
        try {
            engine.currency.define(currencies?.let(CurrencySet::decode) ?: CurrencySet())
            engine.shops.define(shops?.let(ShopSet::decode) ?: ShopSet())
        } catch (e: SerializationException) {
            engine.logger.log("Could not read the currencies or shops: ${e.message}", LogLevel.WARN)
        }
    }

    private fun loadWeapons() {
        val text = assetPaths.readText(ProjectLayout.assetPath("Data/game.${WeaponSet.EXTENSION}"))
        try {
            engine.weapons.define(text?.let(WeaponSet::decode) ?: WeaponSet())
        } catch (e: SerializationException) {
            engine.logger.log("Could not read the weapons: ${e.message}", LogLevel.WARN)
        }
    }

    private fun loadQuests() {
        val text = assetPaths.readText(ProjectLayout.assetPath("Data/${QuestSet.FILE_NAME}"))
        if (text == null) {
            engine.quests.define(QuestSet())
            return
        }
        try {
            engine.quests.define(QuestSet.decode(text))
        } catch (e: SerializationException) {
            engine.logger.log("Could not read ${QuestSet.FILE_NAME}: ${e.message}", LogLevel.WARN)
        }
    }

    /** Before [loadQuests]: a quest that completes as it is defined can give XP. */
    private fun loadSkills() {
        val text = assetPaths.readText(ProjectLayout.assetPath("Data/${SkillSet.FILE_NAME}"))
        val set = try {
            text?.let(SkillSet::decode) ?: SkillSet()
        } catch (e: SerializationException) {
            engine.logger.log("Could not read ${SkillSet.FILE_NAME}: ${e.message}", LogLevel.WARN)
            SkillSet()
        }
        engine.skills.define(set)
    }

    fun openPackedScene(project: Project, pack: PackSource, assetAtlas: Atlas, headerSize: Int): Boolean {
        val assets = engine.assetsManager
        assets.initAssetsResolver(assetAtlas, pack, headerSize)
        CollisionMeshes.source = PackedGuids.collisionMeshSource(assetPaths)
        TerrainAssets.source = TerrainAssetSource.forPack(assetPaths)
        FractureAssets.source = FractureAssetSource.forPack(assetPaths)
        ModelCpuMeshes.source = CpuMeshSource.forPack(assetPaths)

        val scene = loadPackedScene(project.defaultScene) ?: run {
            engine.logger.logEngine("Failed to load scene", LogLevel.ERROR)
            return false
        }
        val scripting = engine.systemManager.getSystem<ScriptingSystem>()
        scripting?.sceneSource = PackedScenes(packedScenePaths(assetAtlas), ::loadPackedScene)
        engine.sceneManager.openScene(scene)
        return true
    }

    private fun loadPackedScene(path: String): Scene? {
        val assets = engine.assetsManager
        val scene = assets.resolve<Scene>(path) ?: return null
        scene.children.forEach { gameObject ->
            gameObject.getComponent<RenderComponent>()?.resolveModelFromByteArray(assets)
            gameObject.getComponent<Animator>()?.let { animator ->
                val resolved = animator.animations.mapNotNull { assets.resolveAnimation(it.path) }
                animator.animations.clear()
                animator.animations.addAll(resolved)
            }
        }
        return scene
    }

    /** On project close. */
    fun reset() {
        postProcessConfig.projectDefaults = PostProcessProfile()
        ProjectStrings.unload(engine.gameStrings)
        Physics3DFactory.defaultBackend = PhysicsBackend.BULLET
        Physics3DFactory.solverIterations = SolverIterations.DEFAULT
        Physics3DFactory.collisionLayers = CollisionLayerTable()
        NetSettings.config = NetConfig()
        PlatformSettings.steam = SteamSettings()
        OnlineConfig.settings = OnlineSettings()
        OnlineConfig.dataDirectory = null
        engine.replayOptions = ReplayOptions()
        engine.closeGameSaves()
        engine.skills.reset()
        engine.systemManager.getSystem<ScriptingSystem>()?.sceneSource = null
        assetPaths.projectRoot = null
        CollisionMeshes.source = CollisionMeshSource.NONE
        TerrainAssets.source = TerrainAssetSource.NONE
        FractureAssets.source = FractureAssetSource.NONE
        ModelCpuMeshes.source = CpuMeshSource.NONE
        ProjectSurfaces.reset()
    }
}

private fun warnAboutUnknownQuests(engine: Engine) {
    val used = engine.skills.set
    val questWarnings = used.warnings(quests = engine.quests.all.map { it.id }.toSet()) - used.warnings().toSet()
    questWarnings.forEach { engine.logger.log(it, LogLevel.WARN) }
}
