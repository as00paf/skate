package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.assets.terrain.TerrainAssetSource
import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.assets.fracture.FractureAssetSource
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.physics3d.ModelCollisionMeshSource
import com.pafoid.skate.engine.physics3d.CollisionMeshSource
import com.pafoid.skate.engine.physics3d.CollisionMeshes
import com.pafoid.skate.engine.assets.cpumesh.CpuMeshSource
import com.pafoid.skate.engine.assets.cpumesh.ModelCpuMeshes
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.project.EngineAssetCopier
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.editor.terrain.TerrainSettingsSave
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.editor.vcs.ConflictMarkers
import com.pafoid.skate.editor.vcs.JGitVcsService
import com.pafoid.skate.editor.vcs.VcsSettings
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.engine.render.post.PostProcessConfig
import java.io.File

/** Scenes decoded off the main thread (EDT-56); [failed] lists the files that could not be read, with the reason. */
class DecodedScenes(val scenes: List<Scene>, val failed: List<String>)

/**
 * A project read and its scenes decoded in the background, ready to open on the main thread (EDT-56). [paths] resolve
 * the scenes' references in the project's folder before it is open (EDT-117 prefetches with them).
 */
class PreparedProject(val project: Project, val scenes: DecodedScenes, val paths: AssetPaths = AssetPaths())

class ProjectManager(
    private val engine: Engine,
    /** Where the open project's post-processing defaults live at runtime (REN-45 §3.3); tests pass their own. */
    private val postProcessConfig: PostProcessConfig = PostProcessConfig.shared,
) {
    private val runtime = ProjectRuntime(engine, postProcessConfig)
    private val engineAssetCopier = EngineAssetCopier()
    private val projectCreator = ProjectCreator(engine.serializer, engineAssetCopier)

    /** Editor Settings › Version Control (EDT-105): the branch, line endings and author of a new project's repository. */
    var vcsSettings: () -> VcsSettings = { VcsSettings() }

    private val eventSystem = engine.eventSystem
    private val logger = engine.logger
    /** EDT-96: saves inspector edits of linked terrains into their assets when a dirty scene is saved on close. */
    internal var terrainSettingsSave = TerrainSettingsSave()
    private val sceneManager = engine.sceneManager

    var currentProject: Project? = null
        private set

    /** Why the last open or save failed, for the error dialog (EDT-10); null after a success. */
    @Volatile
    var lastError: String? = null
        private set

    /**
     * True when the open project has changes not yet written to its file (EDT-120: post-processing defaults edited in
     * the editor). [saveProject] clears it; the close prompt lists the project while it is set.
     */
    @Volatile
    var isProjectDirty: Boolean = false

    private var assetRegistry: AssetRegistry? = null

    init {
        // EDT-120: edits of the defaults (Post-Processing window, render graph stage toggles, their undo) go back
        // into the open project, which then has unsaved changes. Setting them on open is not an edit: same profile.
        postProcessConfig.addDefaultsListener { profile ->
            val project = currentProject ?: return@addDefaultsListener
            if (project.postProcess == profile) return@addDefaultsListener
            project.postProcess = profile
            isProjectDirty = true
        }
    }

    /** Registry rooted at the current project folder (not scanned), or null when no project is open. */
    fun assetRegistry(): AssetRegistry? {
        val root = currentProject?.getProjectFile()?.absoluteFile?.parentFile ?: return null
        if (assetRegistry?.root != root) assetRegistry = AssetRegistry(root)
        return assetRegistry
    }

    private val assetPaths get() = engine.serializer.assetPaths

    /**
     * Creates [name] in [folder] from [settings] through the shared [ProjectCreator] (EDT-59, EDT-114) and opens it:
     * [buildProject] then [openCreatedProject], on one thread. The editor runs the two apart, behind the loading
     * screen (EDT-111). [preparedDir] is the folder [prepareProjectFolder] already filled off the main thread (EDT-56).
     */
    fun createProject(
        name: String,
        folder: File,
        settings: NewProjectSettings = NewProjectSettings(),
        preparedDir: File? = null,
    ): Result<Project> = buildProject(name, folder, settings, preparedDir).mapCatching { openCreatedProject(it).getOrThrow() }

    /**
     * The scenes part of Create Project, safe on a background thread (EDT-111): builds the template's scenes, writes
     * them and the project file, and decodes the scenes back, as Open Project does ([prepareProject]). It uses a
     * serializer and a references-only prefab generator of its own (GPL-37), so the open project is not touched.
     */
    fun buildProject(
        name: String,
        folder: File,
        settings: NewProjectSettings = NewProjectSettings(),
        preparedDir: File? = null,
    ): Result<PreparedProject> = runCatching {
        val projectDir = (preparedDir ?: prepareProjectFolder(name, folder, settings).getOrThrow()).absoluteFile
        val serializer = Serializer(AssetPaths().apply { projectRoot = projectDir })
        // The editor's generator loads assets: its references-only twin (GPL-37) is a separate object, safe here.
        val prefabs = engine.prefabsGenerator.referencesOnly()
        val vcs = vcsSettings
        val creator = ProjectCreator(serializer, engineAssetCopier, vcsFor = { JGitVcsService(it, vcs) }, author = { vcs().author(configured = null) })
        val project = creator.finish(projectDir, name, settings, prefabs).getOrThrow()
        PreparedProject(project, decodeScenes(project, serializer), serializer.assetPaths)
    }.onFailure { logger.logEditor("Could not create project: ${it.message}", LogLevel.ERROR) }

    /**
     * The main-thread part of Create Project (EDT-111): closes the open project and opens [prepared], whose files and
     * decoded scenes [buildProject] made. Only engine state and the scene list change here.
     */
    fun openCreatedProject(prepared: PreparedProject): Result<Project> {
        return try {
            val project = prepared.project
            if (hasProject()) closeProject()
            val projectDir = project.getProjectDirectory().absoluteFile
            assetPaths.projectRoot = projectDir // scenes are saved project-relative (AST-09)
            // What ProjectCreator.finish set on the shared generator when it ran here: live prefab spawns write there.
            engine.prefabsGenerator.projectAssetsDir = ProjectLayout.assetsDir(projectDir).absolutePath + File.separator

            currentProject = project
            // Physics, network, Steam, saves, seed, input mappings and post-processing defaults (ECS-48).
            runtime.apply(project, packed = false)
            // EDT-154: a new project reads its meshRef, terrain and fracture GUIDs from its folder at once, as an opened one does
            useProjectAssetSources()
            // ProjectCreator.finish wrote the project file: nothing to save.
            isProjectDirty = false
            // Open the new project's scenes so the editor (hierarchy, viewport) shows them immediately.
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
     * The file part of [createProject], safe on a background thread (EDT-56): the project folder and its typed
     * sub-folders, the strings file, the engine defaults, the template's own files, the splash image and the AI files
     * ([ProjectCreator.prepare]). Fails when the project exists or [settings] are invalid.
     */
    fun prepareProjectFolder(name: String, folder: File, settings: NewProjectSettings = NewProjectSettings()): Result<File> {
        logger.logEditor("Creating project: $name in ${folder.absolutePath} from the ${settings.template} template")
        folder.mkdirs()
        return projectCreator.prepare(name, folder, settings).onFailure {
            logger.logEditor("Could not create project: ${it.message}", LogLevel.ERROR)
        }
    }

    /**
     * The file part of [openProjectFile], safe on a background thread (EDT-56): reads [projectFile] and decodes its
     * scenes. Scene references resolve in the folder the project is in, with a serializer of its own, so the open
     * project is not touched. Null (and [lastError] set) when the project file cannot be read.
     */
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
        // Unchanged copies of the basic shaders follow the engine (AST-26 §5.2): refreshed silently, off the UI thread (EDT-171).
        runCatching { engineAssetCopier.refreshUnchangedShaders(projectFile.absoluteFile.parentFile) }
            .onSuccess { if (it.isNotEmpty()) logger.logEditor("Updated ${it.size} unchanged engine shader copies") }
        val serializer = Serializer(AssetPaths().apply { projectRoot = projectFile.absoluteFile.parentFile })
        val decoded = decodeScenes(project, serializer)
        // ECS-36: component setup and prefab refresh happen here too, so opening only uploads assets and swaps scenes.
        decoded.scenes.forEach { sceneManager.prepareScene(it, serializer.assetPaths) }
        return PreparedProject(project, decoded, serializer.assetPaths)
    }

    /** Opens [projectFile]; [prepared] skips the reading already done by [prepareProject]. */
    fun openProjectFile(projectFile: File, prepared: PreparedProject? = null): Boolean {
        val ready = prepared ?: prepareProject(projectFile) ?: return false
        lastError = null
        if (hasProject()) closeProject()
        // References in the project file and its scenes are relative to the folder the project is in now (AST-09).
        assetPaths.projectRoot = projectFile.absoluteFile.parentFile
        assetPaths.engineDefaults.invalidate()
        return try {
            openProject(ready.project, scenes = ready.scenes)
        } catch (e: Exception) {
            currentProject = null
            assetPaths.projectRoot = null
            fail("Could not open ${projectFile.absolutePath}: ${e.message ?: e.javaClass.simpleName}")
        }
    }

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

    /** [pack] gives random access to the exported game's `game.bin` (AST-40); null opens the project from its folder. */
    fun openProject(
        project: Project,
        pack: PackSource?,
        assetAtlas: Atlas? = null,
        headerSize: Int = 0,
        scenes: DecodedScenes? = null,
    ): Boolean {
        if (hasProject()) closeProject()

        currentProject = project
        // Physics, network, Steam, saves, seed, input mappings and post-processing defaults (shared with the game, ECS-48).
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

    fun closeProject() {
        val project = currentProject ?: run {
            logger.logEditor("No project to close")
            return
        }
        logger.logEditor("Closing project: ${project.name}")
        // Stops Play and restores the pre-play scene, so runtime state is not saved below (EDT-45).
        eventSystem.publish(ProjectEvent.Closing(project))

        try {
            // EDT-165: the folder the editor saves scenes to (as SaveSceneCommand). defaultScene is a file path, so joining it
            // here wrote to "Scenes/<absolute path>/MainScene.scene", which Windows rejects.
            val scenesDir = File(project.getProjectDirectory(), ProjectLayout.SCENES_DIR)
            val openScenesCopy = sceneManager.openScenes.toList()
            openScenesCopy.forEach { scene ->
                if (scene.isDirty) {
                    // EDT-96: inspector edits of a linked terrain live in its asset, applied over the scene on reopen
                    runCatching { terrainSettingsSave.saveChanged(scene) }.onFailure {
                        logger.logEditor("Warning: Failed to save terrain assets of ${scene.name}: ${it.message}", LogLevel.WARN)
                    }
                    val saved = sceneManager.saveScene(scene, scenesDir.path)
                    if (!saved) logger.logEditor(
                        "Warning: Failed to save dirty scene ${scene.name} before closing project",
                        LogLevel.WARN
                    )
                }
            }
        } catch (e: Exception) {
            logger.logEditor("Error while saving open scenes during close: ${e.message}", LogLevel.WARN)
        }
        // ECS-25: the scenes above are written in the background; the files must be complete before a reopen reads them.
        sceneManager.flushSaves()

        sceneManager.closeAllScenes()
        engine.systemManager.resetSystemCaches()

        currentProject = null
        // After clearing the project, so the post-processing listener does not write the reset into it.
        runtime.reset()
        isProjectDirty = false

        eventSystem.publish(ProjectEvent.Closed(project))
    }

    /** Engine asset caches that resolve GUIDs through the open project's registry (editor, not an exported game). */
    private fun useProjectAssetSources() {
        val registry = assetRegistry()
        // PHY-24 / AST-35: meshRef GUIDs resolve through the project's registry (scanned once on the first miss).
        CollisionMeshes.source = registry?.let { editorCollisionMeshSource(it, assetPaths) } ?: CollisionMeshSource.NONE
        // AST-36: `.skterrain` GUIDs resolve to folders in the project (hot reloaded).
        TerrainAssets.source = registry?.let { TerrainAssetSource.forRegistry(it) } ?: TerrainAssetSource.NONE
        // AST-61: `.skfracture` GUIDs resolve to files in the project (hot reloaded).
        FractureAssets.source = registry?.let { FractureAssetSource.forRegistry(it) } ?: FractureAssetSource.NONE
        // AST-63 / EDT-156: models' CPU meshes (runtime fracture) are read from the project's files.
        ModelCpuMeshes.source = registry?.let { CpuMeshSource.forRegistry(it) } ?: CpuMeshSource.NONE
    }

    private fun loadDefaultScenes(project: Project, decoded: DecodedScenes? = null) {
        val defaultSceneFile = File(project.defaultScene)

        if (!defaultSceneFile.exists()) {
            logger.logEditor("No default scene found at ${defaultSceneFile.absolutePath}", LogLevel.ERROR)
            eventSystem.publish(EditorError("error.open_scene.title", defaultSceneFile.absolutePath, "error.default_scene_missing.message"))
            return
        }

        // A missing or broken scene file is reported and skipped; the others still open (EDT-10).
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
 * Collision models in the editor (PHY-24, AST-35): GUIDs (and project paths, `engine:` references) through [registry],
 * scanned once on the first miss because the editor does not scan it on open; files through [paths].
 */
internal fun editorCollisionMeshSource(registry: AssetRegistry, paths: AssetPaths) = ModelCollisionMeshSource(
    resolve = { ref -> registry.resolve(ref) ?: run { registry.scan(); registry.resolve(ref) } },
    localPath = paths::localPath,
)
