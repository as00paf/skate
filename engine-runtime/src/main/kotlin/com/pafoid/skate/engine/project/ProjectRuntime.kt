package com.pafoid.skate.engine.project

import com.pafoid.skate.engine.assets.cpumesh.CpuMeshSource
import com.pafoid.skate.engine.assets.cpumesh.ModelCpuMeshes
import com.pafoid.skate.engine.assets.fracture.FractureAssetSource
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.pack.PackedStrings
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
import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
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

    /**
     * The pack's string tables are in `Engine.gameStrings` before the game data and the scene load, since quests,
     * widgets and scripts read text while they do. False when the default scene is missing.
     */
    fun openPacked(project: Project, pack: PackSource, assetAtlas: Atlas, headerSize: Int): Boolean {
        openPack(pack, assetAtlas, headerSize)
        loadPackedStrings()
        apply(project, packed = true)
        return openPackedScene(project, assetAtlas)
    }

    /**
     * References resolve in the project folder, or stay relative when [packed]. The save slots are the player's when
     * [packed], else the project folder's own, so Play in the editor never touches an exported game's saves.
     * The game data files are read here, so a packed game's pack must be open already: use [openPacked].
     */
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
        engine.openGameSaves(project.name, savesDirectory(project, packed))
        engine.random.reseed(resolveSeed(project.randomSeed))
        assetPaths.projectRoot = if (packed) null else project.getProjectDirectory().absoluteFile
        if (!packed) ProjectStrings.load(engine.gameStrings, project.getProjectDirectory())
        ProjectGameData(engine).load()
        engine.systemManager.getSystem<InputSystem>()?.mappings = project.gameplaySettings.inputMappings
    }

    private fun savesDirectory(project: Project, packed: Boolean) =
        if (packed) {
            defaultSaveDirectory(project.name)
        } else {
            ProjectLayout.playSavesDir(project.getProjectDirectory().absoluteFile)
        }

    private fun openPack(pack: PackSource, assetAtlas: Atlas, headerSize: Int) {
        engine.assetsManager.initAssetsResolver(assetAtlas, pack, headerSize)
        CollisionMeshes.source = PackedGuids.collisionMeshSource(assetPaths)
        TerrainAssets.source = TerrainAssetSource.forPack(assetPaths)
        FractureAssets.source = FractureAssetSource.forPack(assetPaths)
        ModelCpuMeshes.source = CpuMeshSource.forPack(assetPaths)
    }

    private fun loadPackedStrings() {
        if (!PackedStrings.load(engine.gameStrings, engine.assetsManager.assetsResolver)) {
            engine.logger.logGame("The pack has no string tables; UI text shows its keys", LogLevel.WARN)
        }
    }

    private fun openPackedScene(project: Project, assetAtlas: Atlas): Boolean {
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
                val resolved = animator.animations.mapNotNull { assets.resolveAnimation(it.path, it.name) }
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
        PackedStrings.unload(engine.gameStrings)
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
