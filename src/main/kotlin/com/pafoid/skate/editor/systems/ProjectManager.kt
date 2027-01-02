package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.input.copyFrom
import com.pafoid.skate.editor.commands.project.ProjectSceneList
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
import com.pafoid.skate.engine.assets.serialization.FileVersion
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.serialization.writeFailureReason
import com.pafoid.skate.engine.assets.terrain.TerrainAssetSource
import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneWriter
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.lang.reflect.Modifier

class DecodedScenes(val scenes: List<Scene>, val failed: List<String>)

class PreparedProject(
    val project: Project,
    val scenes: DecodedScenes,
    val paths: AssetPaths = AssetPaths(),
    val fileText: String? = null,
)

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

    @Volatile
    var isProjectDirty: Boolean = false

    var projectVersion: FileVersion? = null
        private set
    private var lastInFile: JsonObject? = null
    private var scenesInFile: ProjectSceneList.State? = null

    val hasUnsavedSettings: Boolean
        get() = isProjectDirty || currentProject?.let { encoded(it) != lastInFile } == true

    private fun encoded(project: Project): JsonObject =
        engine.serializer.json.parseToJsonElement(engine.serializer.encodeFile(FileKind.PROJECT, project)).jsonObject

    private fun inFile(project: Project, text: String?) {
        projectVersion = text?.let(::FileVersion)
        lastInFile = encoded(project)
        scenesInFile = ProjectSceneList.State.of(project)
        isProjectDirty = false
    }

    private fun readText(project: Project): String? = runCatching { File(project.projectPath).readText() }.getOrNull()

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

    fun createProject(
        name: String,
        folder: File,
        settings: NewProjectSettings = NewProjectSettings(),
        preparedDir: File? = null,
    ): Result<Project> = buildProject(name, folder, settings, preparedDir).mapCatching { openCreatedProject(it).getOrThrow() }

    fun buildProject(
        name: String,
        folder: File,
        settings: NewProjectSettings = NewProjectSettings(),
        preparedDir: File? = null,
    ): Result<PreparedProject> = runCatching {
        val projectDir = (preparedDir ?: prepareProjectFolder(name, folder, settings).getOrThrow()).absoluteFile
        val serializer = Serializer(AssetPaths().apply { projectRoot = projectDir })
        val prefabs = engine.prefabsGenerator.referencesOnly()
        val vcs = vcsSettings
        val creator = ProjectCreator(
            serializer,
            engineAssetCopier,
            vcsFor = { JGitVcsService(it, vcs) },
            author = { vcs().author(JGitVcsService(projectDir, vcs).configuredAuthor()) },
        )
        val project = creator.finish(projectDir, name, settings, prefabs).getOrThrow()
        PreparedProject(project, decodeScenes(project, serializer), serializer.assetPaths)
    }.onFailure { logger.logEditor("Could not create project: ${it.message}", LogLevel.ERROR) }

    fun openCreatedProject(prepared: PreparedProject): Result<Project> {
        return try {
            val project = prepared.project
            if (hasProject()) closeProject()
            val projectDir = project.getProjectDirectory().absoluteFile
            assetPaths.projectRoot = projectDir
            engine.prefabsGenerator.projectAssetsDir = ProjectLayout.assetsDir(projectDir).absolutePath + File.separator

            currentProject = project
            runtime.apply(project, packed = false)
            useProjectAssetSources()
            inFile(project, prepared.fileText ?: readText(project))
            loadDefaultScenes(project, prepared.scenes)

            logger.logEditor("Project created successfully: ${project.name}")
            eventSystem.publish(ProjectEvent.Created(project))
            Result.success(project)
        } catch (e: Exception) {
            logger.logEditor("Could not create project: ${e.message}", LogLevel.ERROR)
            Result.failure(e)
        }
    }

    fun prepareProjectFolder(name: String, folder: File, settings: NewProjectSettings = NewProjectSettings()): Result<File> {
        logger.logEditor("Creating project: $name in ${folder.absolutePath} from the ${settings.template} template")
        folder.mkdirs()
        return projectCreator.prepare(name, folder, settings).onFailure {
            logger.logEditor("Could not create project: ${it.message}", LogLevel.ERROR)
        }
    }

    fun prepareProject(projectFile: File): PreparedProject? {
        lastError = null
        val path = projectFile.absolutePath
        when {
            !projectFile.isFile -> failed("File not found: $path")
            projectFile.extension !in FileType.PROJECT_FILE.extensions -> failed("Not a .skateproject file: $path")
            else -> return readProject(projectFile)?.let { (project, text) -> prepareProject(project, text) }
        }
        return null
    }

    private fun readProject(projectFile: File): Pair<Project, String>? {
        val path = projectFile.absolutePath
        logger.logEditor("Opening project: $path")
        return try {
            val text = projectFile.readText()
            ProjectFileReader.decode(engine.serializer, text, projectFile) to text
        } catch (e: Exception) {
            failed("Could not read $path: ${e.message ?: e.javaClass.simpleName}")
            null
        }
    }

    fun prepareProject(project: Project, fileText: String? = null): PreparedProject {
        val root = project.getProjectFile().absoluteFile.parentFile
        runCatching { engineAssetCopier.refreshUnchangedShaders(root) }
            .onSuccess { if (it.isNotEmpty()) logger.logEditor("Updated ${it.size} unchanged engine shader copies") }
        val serializer = Serializer(AssetPaths().apply { projectRoot = root })
        val decoded = decodeScenes(project, serializer)
        decoded.scenes.forEach { sceneManager.prepareScene(it, serializer.assetPaths) }
        return PreparedProject(project, decoded, serializer.assetPaths, fileText)
    }

    var importCacheBudget: () -> Long = { ImportCache.DEFAULT_MAX_BYTES }

    internal var importCacheSweep: Job? = null
        private set

    fun openProjectFile(projectFile: File, prepared: PreparedProject? = null): Boolean {
        val ready = prepared ?: prepareProject(projectFile) ?: return false
        lastError = null
        if (hasProject()) closeProject()
        assetPaths.projectRoot = projectFile.absoluteFile.parentFile
        assetPaths.engineDefaults.invalidate()
        return try {
            openProject(ready.project, scenes = ready.scenes).also { opened ->
                ready.fileText?.let { projectVersion = FileVersion(it) }
                if (opened) sweepImportCache(projectFile.absoluteFile.parentFile)
            }
        } catch (e: Exception) {
            currentProject = null
            assetPaths.projectRoot = null
            fail("Could not open ${projectFile.absolutePath}: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun sweepImportCache(projectDir: File): Job {
        importCacheSweep?.cancel()
        return ImportCache.shared(projectDir).sweepAsync(engine.jobSystem, importCacheBudget())
            .also { importCacheSweep = it }
    }

    private fun stopImportCacheSweep(projectDir: File) {
        val sweep = importCacheSweep ?: return
        importCacheSweep = null
        sweep.cancel()
        ImportCache.shared(projectDir).flush()
    }

    private fun fail(reason: String): Boolean {
        failed(reason)
        return false
    }

    private fun failed(reason: String) {
        lastError = reason
        logger.logEditor(reason, LogLevel.ERROR)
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
        inFile(project, readText(project))

        if (pack == null || assetAtlas == null || headerSize <= 0) {
            runtime.apply(project, packed = pack != null)
            useProjectAssetSources()
            loadDefaultScenes(project, scenes)
        } else if (!runtime.openPacked(project, pack, assetAtlas, headerSize)) {
            return false
        }

        eventSystem.publish(ProjectEvent.Opened(project))
        logger.logEditor("Project opened successfully: ${project.name}")

        return true
    }

    fun useSettings(project: Project) {
        currentProject = project
        runtime.apply(project, packed = false)
    }

    fun closeProject(saveDirtyScenes: Boolean = true) {
        val project = currentProject ?: run {
            logger.logEditor("No project to close")
            return
        }
        logger.logEditor("Closing project: ${project.name}")
        eventSystem.publish(ProjectEvent.Closing(project))

        try {
            val scenesDir = File(project.getProjectDirectory(), ProjectLayout.SCENES_DIR)
            val dirtyScenes = if (saveDirtyScenes) sceneManager.openScenes.filter { it.isDirty } else emptyList()
            dirtyScenes.forEach { scene ->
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
        sceneManager.flushSaves()
        stopImportCacheSweep(project.getProjectDirectory())

        sceneManager.closeAllScenes()
        engine.systemManager.resetSystemCaches()

        currentProject = null
        runtime.reset()
        isProjectDirty = false

        eventSystem.publish(ProjectEvent.Closed(project))
    }

    private fun useProjectAssetSources() {
        val registry = assetRegistry()
        CollisionMeshes.source = registry?.let { editorCollisionMeshSource(it, assetPaths) } ?: CollisionMeshSource.NONE
        TerrainAssets.source = registry?.let { TerrainAssetSource.forRegistry(it) } ?: TerrainAssetSource.NONE
        FractureAssets.source = registry?.let { FractureAssetSource.forRegistry(it) } ?: FractureAssetSource.NONE
        ModelCpuMeshes.source = registry?.let { CpuMeshSource.forRegistry(it, assetPaths) } ?: CpuMeshSource.NONE
    }

    private fun loadDefaultScenes(project: Project, decoded: DecodedScenes? = null) {
        val defaultSceneFile = File(project.defaultScene)

        if (!defaultSceneFile.exists()) {
            logger.logEditor("No default scene found at ${defaultSceneFile.absolutePath}", LogLevel.ERROR)
            eventSystem.publish(EditorError("error.open_scene.title", defaultSceneFile.absolutePath, "error.default_scene_missing.message"))
            return
        }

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

    private fun decodeScenes(project: Project, serializer: Serializer): DecodedScenes {
        val failed = mutableListOf<String>()
        val scenes = project.scenesPath.mapNotNull { path ->
            val file = File(path)
            try {
                val text = file.readText()
                serializer.decodeFile<Scene?>(FileKind.SCENE, ConflictMarkers.requireClean(file.name, text))
                    ?.also {
                        it.sourceFile = file
                        it.fileVersion = FileVersion(text)
                    }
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
            val text = engine.serializer.encodeFile(FileKind.PROJECT, project)
            SceneWriter.writeAtomically(File(project.projectPath), text)
            inFile(project, text)
            eventSystem.publish(ProjectEvent.Saved(project))
        } catch (e: Exception) {
            return fail("Could not write ${project.projectPath}: ${writeFailureReason(e)}")
        }

        return true
    }

    fun loadFromFile(): List<File> {
        val project = currentProject ?: return emptyList()
        val file = project.getProjectFile()
        val text = file.readText()
        val scenesBefore = project.scenesPath.toSet()
        takeSettings(project, ProjectFileReader.decode(engine.serializer, text, file))
        runtime.apply(project, packed = false)
        inFile(project, text)
        eventSystem.publish(ProjectEvent.Reloaded(project))
        return project.scenesPath.filter { it !in scenesBefore }.map { File(it).absoluteFile.normalize() }
    }

    private fun takeSettings(open: Project, read: Project) {
        val mappings = open.gameplaySettings.inputMappings
        Project::class.java.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && it.trySetAccessible() }
            .forEach { it.set(open, it.get(read)) }
        mappings.copyFrom(read.gameplaySettings.inputMappings)
        open.gameplaySettings = read.gameplaySettings.copy(inputMappings = mappings)
    }

    fun saveSceneList(): Boolean {
        val project = currentProject ?: return false
        val serializer = engine.serializer
        return runCatching {
            val file = File(project.projectPath)
            val text = file.readText()
            val changedByOthers = projectVersion?.differsFrom(text) == true
            if (changedByOthers) keepScenesOfOthers(project, text, file)
            val sceneList = encoded(project).filterKeys { it in SCENE_LIST_FIELDS }
            val stored = serializer.migrations.upgrade(FileKind.PROJECT, serializer.json.parseToJsonElement(text))
            val merged = serializer.migrations
                .stamp(FileKind.PROJECT, JsonObject(stored + sceneList))
            val written = serializer.json.encodeToString(JsonObject.serializer(), merged)
            SceneWriter.writeAtomically(file, written)
            if (!changedByOthers) projectVersion = FileVersion(written)
            lastInFile = lastInFile?.let { JsonObject(it + sceneList) }
            scenesInFile = ProjectSceneList.State.of(project)
        }.onFailure {
            isProjectDirty = true
            logger.logEditor("Could not write the scene list to ${project.projectPath}: ${it.message}", LogLevel.WARN)
        }.isSuccess
    }

    private fun keepScenesOfOthers(project: Project, text: String, file: File) {
        val known = scenesInFile ?: return
        val theirs = ProjectSceneList.State.of(ProjectFileReader.decode(engine.serializer, text, file))
        ProjectSceneList.State.of(project).withChanges(known, theirs).restore(project)
    }

    fun getProjectDirectory(): File? {
        return currentProject?.getProjectDirectory()
    }

    fun hasProject(): Boolean = currentProject != null
}

private val SCENE_LIST_FIELDS = setOf("scenesPath", "defaultScene", "testScenes")

internal fun editorCollisionMeshSource(registry: AssetRegistry, paths: AssetPaths) = ModelCollisionMeshSource(
    resolve = { ref -> registry.resolve(ref) ?: run { registry.scan(); registry.resolve(ref) } },
    localPath = paths::localPath,
)
