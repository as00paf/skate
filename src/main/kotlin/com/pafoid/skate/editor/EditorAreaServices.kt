package com.pafoid.skate.editor

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.assetstore.AssetStoreImports
import com.pafoid.skate.editor.imgui.components.MaterialFiles
import com.pafoid.skate.editor.imgui.components.TinyMaterialFileDialogs
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.BackgroundJobs
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.terrain.TerrainService
import com.pafoid.skate.editor.ui.windows.assetBrowser.EngineAssetFiles
import com.pafoid.skate.editor.ui.windows.assetBrowser.EngineAssets
import com.pafoid.skate.editor.ui.windows.osm.CityImports
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import java.io.File

@Suppress("SpreadOperator")
internal object EditorAreaServices {
    fun create(engine: Engine, projectManager: ProjectManager, session: EditorSession): List<EditorService> {
        val projectDir = { projectManager.getProjectDirectory()?.takeIf { projectManager.hasProject() }?.absoluteFile }
        val register: (File) -> Unit = { file -> projectManager.assetRegistry()?.register(file) }
        val jobs = BackgroundJobs.of(engine.jobSystem)
        return listOf(
            MaterialFiles(
                session,
                projectDir = { projectManager.currentProject?.getProjectFile()?.absoluteFile?.parentFile },
                resolveTexture = engine.assetsManager::getTexture,
                dialogs = TinyMaterialFileDialogs(engine.stringManager),
                resolveModel = engine.assetsManager::loadModel,
            ),
            AssetStoreImports(session, AssetStoreImports.jobRunner(engine.jobSystem)),
            TerrainService(session),
            CityImports(
                session,
                register = register,
                generator = { projectDir()?.let { CityGenerator(it, engine.serializer) } },
                backend = { projectManager.currentProject?.physicsBackend ?: PhysicsBackend.BULLET },
                jobs = jobs,
                report = { key, args, error ->
                    val level = if (error) LogLevel.ERROR else LogLevel.INFO
                    engine.logger.logEditor(engine.stringManager.getString(key, *args.toTypedArray()), level)
                },
            ),
            EngineAssets(
                session,
                projectDir = projectDir,
                files = EngineAssetFiles(
                    register = register,
                    delete = { file -> projectManager.assetRegistry()?.delete(file) ?: file.delete() },
                    invalidate = { engine.assetsManager.paths.engineDefaults.invalidate() },
                ),
                jobs = jobs,
            ),
        )
    }
}
