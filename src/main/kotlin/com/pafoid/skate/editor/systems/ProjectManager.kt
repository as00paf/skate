package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.project.EngineAssetCopier
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.editor.terrain.TerrainSettingsSave
import com.pafoid.skate.editor.vcs.ConflictMarkers
import com.pafoid.skate.editor.vcs.JGitVcsService
import com.pafoid.skate.editor.vcs.VcsSettings
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.assets.cooked.sweepAsync
import com.pafoid.skate.engine.assets.cpumesh.CpuMeshSource
import com.pafoid.skate.engine.assets.cpumesh.ModelCpuMeshes
import com.pafoid.skate.engine.assets.fracture.FractureAssetSource
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.terrain.TerrainAssetSource
import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.physics3d.CollisionMeshSource
import com.pafoid.skate.engine.physics3d.CollisionMeshes
import com.pafoid.skate.engine.physics3d.ModelCollisionMeshSource
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessProfile
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.coroutines.Job
import java.io.File

class DecodedScenes(val scenes: List<Scene>, val failed: List<String>)

/** A project read and its scenes decoded in the background, ready to open on the main thread. */
class PreparedProject(val project: Project, val scenes: DecodedScenes, val paths: AssetPaths = AssetPaths())

class ProjectManager(
    private val engine: Engine,
    private val postProcessConfig: PostProcessConfig = PostProcessConfig.shared,
    private val engineAssetCopier: EngineAssetCopier = EngineAssetCopier(),
) {
    private val runtime = ProjectRuntime(engine, postProcessConfig)
    private val projectCreator = ProjectCreator(engine.serializer, engineAssetCopier)

    var vcsSettings: () -> VcsSettings = { VcsSettings() }

    private val eventSystem = engine.eventSystem
    private val logger = engine.logger
    internal var terrainSettingsSave = TerrainSettingsSave()
    private val sceneManager = engine.sceneManager

    var currentProject: Project? = null
        private set

    @Volatile
    var lastError: String? = null
        private set

    /**
     * True when the open project has changes not yet written to its file (post-processing defaults edited in the
     * editor).
     */
    @Volatile
    var isProjectDirty: Boolean = false

    private var assetRegistry: AssetRegistry? = null

    init {
        val keepEditedDefaults = ::keepEditedDefaults
        postProcessConfig.addDefaultsListener(keepEditedDefaults)
        engine.onDestroy { postProcessConfig.removeDefaultsListener(keepEditedDefaults) }
    }

    private fun keepEditedDefaults(profile: PostProcessProfile) {
        val project = currentProject ?: return
        if (project.postProcess == profile) return
        project.postProcess = profile
        isProjectDirty = true
    }

    fun assetRegistry(): AssetRegistry? {
        val root = currentProject?.getProjectFile()?.absoluteFile?.parentFile ?: return null
        if (assetRegistry?.root != root) assetRegistry = AssetRegistry(root)
        return assetRegistry
    }

    private val assetPaths get() = engine.serializer.assetPaths

    /**
     * Creates [name] in [folder] from [settings] through the shared [ProjectCreator] and opens it: [buildProject] then
     * [openCreatedProject], on one thread.
     */
    fun createProject(
        name: String,
        folder: File,
        settings: NewProjectSettings = NewProjectSettings(),
        preparedDir: File? = null,
    ): Result<Project> = buildProject(name, folder, settings, preparedDir).mapCatching { openCreatedProject(it).getOrThrow() }

    /**
     * The scenes part of Create Project, safe on a background thread: builds the template's scenes, writes them and the
     * project file, and decodes the scenes back, as Open Project does ([prepareProject]).
     */
    fun buildProject(
        name: String,
        folder: File,
        settings: NewProjectSettings = NewProjectSettings(),
        preparedDir: File? = null,
    ): Result<PreparedProject> = runCatching {
        val projectDir = (preparedDir ?: prepareProjectFolder(name, folder, settings).getOrThrow()).absoluteFile
        val serializer = Serializer(AssetPaths().apply { projectRoot = projectDir })
        // The editor's generator loads assets: its references-only twin is a separate object, safe here.
        val prefabs = engine.prefabsGenerator.referencesOnly()
        val vcs = vcsSettings
        val creator = ProjectCreator(serializer, engineAssetCopier, vcsFor = { JGitVcsService(it, vcs) }, author = { vcs().author(configured = null) })
        val project = creator.finish(projectDir, name, settings, prefabs).getOrThrow()
        PreparedProject(project, decodeScenes(project, serializer), serializer.assetPaths)
    }.onFailure { logger.logEditor("Could not create project: ${it.message}", LogLevel.ERROR) }

    /**
     * The main-thread part of Create Project: closes the open project and opens [prepared], whose files and decoded
     * scenes [buildProject] made.
     */
    fun openCreatedProject(prepared: PreparedProject): Result<Project> {
        return try {
            val project = prepared.project
            if (hasProject()) closeProject()
            val projectDir = project.getProjectDirectory().absoluteFile
            assetPaths.projectRoot = projectDir // scenes are saved project-relative
            // What ProjectCreator.finish set on the shared generator when it ran here: live prefab spawns write there.
            engine.prefabsGenerator.projectAssetsDir = ProjectLayout.assetsDir(projectDir).absolutePath + File.separator

            currentProject = project
            runtime.apply(project, packed = false)
            useProjectAssetSources()
            // ProjectCreator.finish wrote the project file: nothing to save.
            isProjectDirty = false
            loadDefaultScenes(project, prepared.scenes)

            logger.logEditor("Project created successfully: ${project.name}")
            eventSystem.publish(ProjectEvent.Created(project))
            Result.success(project)
        } catch (e: Exception) {
            logger.logEditor("Could not create project: ${e.message}", LogLevel.ERROR)
            Result.failure(e)
        }
    }

    /**
     * The file part of [createProject], safe on a background thread: the project folder and its typed sub-folders, the
     * strings file, the engine defaults, the template's own files, the splash image and the AI files
     * ([ProjectCreator.prepare]).
     */
    fun prepareProjectFolder(name: String, folder: File, settings: NewProjectSettings = NewProjectSettings()): Result<File> {
        logger.logEditor("Creating project: $name in ${folder.absolutePath} from the ${settings.template} template")
        folder.mkdirs()
        return projectCreator.prepare(name, folder, settings).onFailure {
            logger.logEditor("Could not create project: ${it.message}", LogLevel.ERROR)
        }
    }

    /** The file part of [openProjectFile], safe on a background thread: reads [projectFile] and decodes its scenes. */
    fun prepareProject(projectFile: File): PreparedProject? {
        lastError = null
        val path = projectFile.absolutePath
        if (!projectFile.isFile) return failed("File not found: $path")
        if (!FileType.PROJECT_FILE.extensions.contains(projectFile.extension)) return failed("Not a .skateproject file: $path")
        logger.logEditor("Opening project: $path")
        val project = try {
            ProjectFileReader.read(engine.serializer, projectFile)
        } catch (e: Exception) {
            return failed("Could not read $path: ${e.message ?: e.javaClass.simpleName}")
        }
        // Unchanged copies of the basic shaders follow the engine: refreshed silently, off the UI thread.
        runCatching { engineAssetCopier.refreshUnchangedShaders(projectFile.absoluteFile.parentFile) }
            .onSuccess { if (it.isNotEmpty()) logger.logEditor("Updated ${it.size} unchanged engine shader copies") }
        val serializer = Serializer(AssetPaths().apply { projectRoot = projectFile.absoluteFile.parentFile })
        val decoded = decodeScenes(project, serializer)
        // Component setup and prefab refresh happen here too, so opening only uploads assets and swaps scenes.
        decoded.scenes.forEach { sceneManager.prepareScene(it, serializer.assetPaths) }
        return PreparedProject(project, decoded, serializer.assetPaths)
    }

    var importCacheBudget: () -> Long = { ImportCache.DEFAULT_MAX_BYTES }

    internal var importCacheSweep: Job? = null
        private set

    fun openProjectFile(projectFile: File, prepared: PreparedProject? = null): Boolean {
        val ready = prepared ?: prepareProject(projectFile) ?: return false
        lastError = null
        if (hasProject()) closeProject()
        // References in the project file and its scenes are relative to the folder the project is in now.
        assetPaths.projectRoot = projectFile.absoluteFile.parentFile
        assetPaths.engineDefaults.invalidate()
        return try {
            openProject(ready.project, scenes = ready.scenes).also { opened ->
                if (opened) sweepImportCache(projectFile.absoluteFile.parentFile)
            }
        } catch (e: Exception) {
            currentProject = null
            assetPaths.projectRoot = null
            fail("Could not open ${projectFile.absolutePath}: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun sweepImportCache(projectDir: File): Job =
        ImportCache.shared(projectDir).sweepAsync(engine.jobSystem, importCacheBudget()).also { importCacheSweep = it }

    private fun fail(reason: String): Boolean {
        failed(reason)
        return false
    }

    private fun failed(reason: String): PreparedProject? {
        lastError = reason
        logger.logEditor(reason, LogLevel.ERROR)
        return null
    }

    fun openProject(
        project: Project,
        binData: ByteArray? = null,
        assetAtlas: Atlas? = null,
        headerSize: Int = 0,
        scenes: DecodedScenes? = null,
    ): Boolean = openProject(project, binData?.let(::ByteArrayPackSource), assetAtlas, headerSize, scenes)

    fun openProject(
        project: Project,
        pack: PackSource?,
        assetAtlas: Atlas? = null,
        headerSize: Int = 0,
        scenes: DecodedScenes? = null,
    ): Boolean {
        if (hasProject()) closeProject()

        currentProject = project
        // Editor: references resolve in the project folder. Exported game: they stay relative and come from the pack.
        runtime.apply(project, packed = pack != null)
        isProjectDirty = false

        if (pack == null || assetAtlas == null || headerSize <= 0) {
            useProjectAssetSources()
            loadDefaultScenes(project, scenes)
        } else if (!runtime.openPackedScene(project, pack, assetAtlas, headerSize)) {
            return false
        }

        eventSystem.publish(ProjectEvent.Opened(project))
        logger.logEditor("Project opened successfully: ${project.name}")

        return true
    }

    /**
     * Closes the open project. [saveDirtyScenes]: the editor writes its changed scenes first (save on close); a
     * headless session passes false, so a dry run or a failed batch leaves the files as they were.
     */
    fun closeProject(saveDirtyScenes: Boolean = true) {
        val project = currentProject ?: run {
            logger.logEditor("No project to close")
            return
        }
        logger.logEditor("Closing project: ${project.name}")
        // Stops Play and restores the pre-play scene, so runtime state is not saved below.
        eventSystem.publish(ProjectEvent.Closing(project))

        try {
            // The folder the editor saves scenes to (as SaveSceneCommand). defaultScene is a file path, so joining it
            // here wrote to "Scenes/<absolute path>/MainScene.scene", which Windows rejects.
            val scenesDir = File(project.getProjectDirectory(), ProjectLayout.SCENES_DIR)
            val dirtyScenes = if (saveDirtyScenes) sceneManager.openScenes.filter { it.isDirty } else emptyList()
            dirtyScenes.forEach { scene ->
                // Inspector edits of a linked terrain live in its asset, applied over the scene on reopen
                runCatching { terrainSettingsSave.saveChanged(scene) }.onFailure {
                    logger.logEditor("Warning: Failed to save terrain assets of ${scene.name}: ${it.message}", LogLevel.WARN)
                }
                val saved = sceneManager.saveScene(scene, scenesDir.path)
                if (!saved) logger.logEditor(
                    "Warning: Failed to save dirty scene ${scene.name} before closing project",
                    LogLevel.WARN
                )
            }
        } catch (e: Exception) {
            logger.logEditor("Error while saving open scenes during close: ${e.message}", LogLevel.WARN)
        }
        // The scenes above are written in the background; the files must be complete before a reopen reads them.
        sceneManager.flushSaves()

        sceneManager.closeAllScenes()
        engine.systemManager.resetSystemCaches()

        currentProject = null
        // After clearing the project, so the post-processing listener does not write the reset into it.
        runtime.reset()
        isProjectDirty = false

        eventSystem.publish(ProjectEvent.Closed(project))
    }

    private fun useProjectAssetSources() {
        val registry = assetRegistry()
        // meshRef GUIDs resolve through the project's registry (scanned once on the first miss).
        CollisionMeshes.source = registry?.let { editorCollisionMeshSource(it, assetPaths) } ?: CollisionMeshSource.NONE
        // `.skterrain` GUIDs resolve to folders in the project (hot reloaded).
        TerrainAssets.source = registry?.let { TerrainAssetSource.forRegistry(it) } ?: TerrainAssetSource.NONE
        // `.skfracture` GUIDs resolve to files in the project (hot reloaded).
        FractureAssets.source = registry?.let { FractureAssetSource.forRegistry(it) } ?: FractureAssetSource.NONE
        // Models' CPU meshes (runtime fracture) are read from the project's files.
        ModelCpuMeshes.source = registry?.let { CpuMeshSource.forRegistry(it) } ?: CpuMeshSource.NONE
    }

    private fun loadDefaultScenes(project: Project, decoded: DecodedScenes? = null) {
        val defaultSceneFile = File(project.defaultScene)

        if (!defaultSceneFile.exists()) {
            logger.logEditor("No default scene found at ${defaultSceneFile.absolutePath}", LogLevel.ERROR)
            eventSystem.publish(EditorError("error.open_scene.title", defaultSceneFile.absolutePath, "error.default_scene_missing.message"))
            return
        }

        // A missing or broken scene file is reported and skipped; the others still open.
        val (scenes, failed) = (decoded ?: decodeScenes(project, engine.serializer)).let { it.scenes to it.failed }
        if (failed.isNotEmpty()) {
            failed.forEach { logger.logEditor("Could not load scene $it", LogLevel.ERROR) }
            eventSystem.publish(EditorError("error.open_scene.title", failed.joinToString("\n")))
        }
        if (scenes.isEmpty()) {
            logger.logEditor("Failed to load default scene from ${defaultSceneFile.absolutePath}", LogLevel.ERROR)
            return
        }
        sceneManager.openScenes(scenes)

        logger.logEditor("Loaded default scene from ${defaultSceneFile.absolutePath}")
    }

    /** Reads and decodes every scene of [project]; touches no engine state, so it can run off the main thread. */
    private fun decodeScenes(project: Project, serializer: Serializer): DecodedScenes {
        val failed = mutableListOf<String>()
        val scenes = project.scenesPath.mapNotNull { path ->
            val file = File(path)
            try {
                serializer.decodeFile<Scene?>(FileKind.SCENE, ConflictMarkers.requireClean(file.name, file.readText()))
                    ?.also { it.sourceFile = file }
            } catch (e: Exception) {
                failed += "${file.absolutePath}: ${e.message ?: e.javaClass.simpleName}"
                null
            }
        }
        return DecodedScenes(scenes, failed)
    }

    fun saveProject(): Boolean {
        lastError = null
        val project = currentProject ?: return fail("No project is open.")

        logger.logEditor("Saving project: ${project.name}")
        try {
            File(project.projectPath).writeText(engine.serializer.encodeFile(FileKind.PROJECT, project))
            isProjectDirty = false
            eventSystem.publish(ProjectEvent.Saved(project))
        } catch (e: Exception) {
            return fail("Could not write ${project.projectPath}: ${e.message ?: e.javaClass.simpleName}")
        }

        return true
    }

    fun getProjectDirectory(): File? {
        return currentProject?.getProjectDirectory()
    }

    fun hasProject(): Boolean = currentProject != null
}

/**
 * Collision models in the editor: GUIDs (and project paths, `engine:` references) through [registry], scanned once on
 * the first miss because the editor does not scan it on open; files through [paths].
 */
internal fun editorCollisionMeshSource(registry: AssetRegistry, paths: AssetPaths) = ModelCollisionMeshSource(
    resolve = { ref -> registry.resolve(ref) ?: run { registry.scan(); registry.resolve(ref) } },
    localPath = paths::localPath,
)
