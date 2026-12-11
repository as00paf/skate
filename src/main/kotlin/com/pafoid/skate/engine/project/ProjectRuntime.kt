package com.pafoid.skate.engine.project

import com.pafoid.skate.engine.assets.cpumesh.CpuMeshSource
import com.pafoid.skate.engine.assets.cpumesh.ModelCpuMeshes
import com.pafoid.skate.engine.assets.fracture.FractureAssetSource
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.terrain.TerrainAssetSource
import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetSettings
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
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.engine.ui.ProjectStrings

/**
 * The part of opening a [Project] that the editor and the exported game share (ECS-48, TLG-12 §6 slice 1), so the game
 * opens its pack without the editor's `ProjectManager`. The editor adds the project folder, its scenes and its events
 * on top.
 */
class ProjectRuntime(
    private val engine: Engine,
    /** Where the project's post-processing defaults live at runtime (REN-45 §3.3); tests pass their own. */
    private val postProcessConfig: PostProcessConfig = PostProcessConfig.shared,
) {
    private val assetPaths get() = engine.serializer.assetPaths

    /** The exported game: [apply]s [project], then opens its default scene from [pack]; false when that scene is missing. */
    fun openPacked(project: Project, pack: PackSource, assetAtlas: Atlas, headerSize: Int): Boolean {
        apply(project, packed = true)
        return openPackedScene(project, pack, assetAtlas, headerSize)
    }

    /**
     * Applies [project]'s engine settings: physics, network, Steam, save slots, random seed, input mappings and
     * post-processing defaults. References resolve in the project folder, or stay relative when [packed] (they come
     * from the pack).
     */
    fun apply(project: Project, packed: Boolean) {
        postProcessConfig.projectDefaults = project.postProcess
        Physics3DFactory.defaultBackend = project.physicsBackend
        Physics3DFactory.solverIterations = project.physicsSolverIterations
        Physics3DFactory.collisionLayers = project.collisionLayers
        NetSettings.config = project.network
        PlatformSettings.steam = project.steam
        // EDT-148: scripts' ctx.saves and the pause menu share the project's save slots (editor and exported game).
        engine.openGameSaves(project.name)
        // ECS-14: Play and the exported game draw from the project's seed (unless -Dskate.seed overrides it).
        engine.random.reseed(resolveSeed(project.randomSeed))
        assetPaths.projectRoot = if (packed) null else project.getProjectDirectory().absoluteFile
        // The project's own HUD and menu text; an exported game reads it from the pack with the engine tables.
        if (!packed) ProjectStrings.load(engine.gameStrings, project.getProjectDirectory())
        // INP-11 / SCR-12: set on the InputSystem directly, so the actions work before any scene is loaded.
        engine.systemManager.getSystem<InputSystem>()?.mappings = project.gameplaySettings.inputMappings
    }

    /** Resolves assets from [pack] and opens [project]'s default scene from it; false when the scene is missing. */
    fun openPackedScene(project: Project, pack: PackSource, assetAtlas: Atlas, headerSize: Int): Boolean {
        val assets = engine.assetsManager
        assets.initAssetsResolver(assetAtlas, pack, headerSize)
        // AST-35: an exported game resolves meshRef GUIDs through the pack's GUID table.
        CollisionMeshes.source = PackedGuids.collisionMeshSource(assetPaths)
        TerrainAssets.source = TerrainAssetSource.forPack(assetPaths)
        FractureAssets.source = FractureAssetSource.forPack(assetPaths)
        // AST-63 / EDT-156: runtime fracture reads models' CPU meshes from the pack.
        ModelCpuMeshes.source = CpuMeshSource.forPack(assetPaths)

        val scene = assets.resolve<Scene>(project.defaultScene) ?: run {
            engine.logger.logEngine("Failed to load scene", LogLevel.ERROR)
            return false
        }
        scene.getComponent<EnvironmentComponent>()?.let { env ->
            env.skyTexture?.filePath?.let { env.skyTexture = assets.resolveTexture(it) }
        }
        scene.children.forEach { gameObject ->
            gameObject.getComponent<RenderComponent>()?.resolveModelFromByteArray(assets)
            gameObject.getComponent<Animator>()?.let { animator ->
                val resolved = animator.animations.mapNotNull { assets.resolveAnimation(it.path) }
                animator.animations.clear()
                animator.animations.addAll(resolved)
            }
        }
        engine.sceneManager.openScene(scene)
        return true
    }

    /** Puts back everything [apply] and [openPackedScene] changed (project closed). */
    fun reset() {
        postProcessConfig.projectDefaults = PostProcessProfile()
        ProjectStrings.unload(engine.gameStrings)
        Physics3DFactory.defaultBackend = PhysicsBackend.BULLET
        Physics3DFactory.solverIterations = SolverIterations.DEFAULT
        Physics3DFactory.collisionLayers = CollisionLayerTable()
        NetSettings.config = NetConfig()
        PlatformSettings.steam = SteamSettings()
        engine.closeGameSaves()
        assetPaths.projectRoot = null
        CollisionMeshes.source = CollisionMeshSource.NONE
        TerrainAssets.source = TerrainAssetSource.NONE
        FractureAssets.source = FractureAssetSource.NONE
        ModelCpuMeshes.source = CpuMeshSource.NONE
    }
}
