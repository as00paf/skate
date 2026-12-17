package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.commands.project.SaveProjectCommand
import com.pafoid.skate.editor.commands.project.SaveSceneCommand
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import java.io.File
import java.util.IdentityHashMap

/**
 * What an operation works on: the engine, the open project and its undo history. The editor builds one from the
 * instances it owns; the CLI and MCP server build one with [headlessEditorSession].
 */
class EditorSession(
    val engine: Engine,
    val projects: ProjectManager,
    val undoRedo: UndoRedoManager,
    /**
     * Opens the [RenderHost] of the pixel operations; null: this session cannot draw (the editor's own session, whose
     * engine already owns the process's GL context).
     */
    private val renderHostFactory: (() -> RenderHost)? = null,
) {
    private var savedUndoCount = undoRedo.getUndoCount()

    val project: Project get() = projects.currentProject ?: throw OpFailure("No project is open")

    val projectFile: File get() = File(project.projectPath).absoluteFile

    val scenes: List<Scene> get() = engine.sceneManager.openScenes.toList()

    /** True when an edit has not been saved yet. */
    val hasChanges: Boolean get() = undoRedo.getUndoCount() != savedUndoCount || projects.isProjectDirty

    /** Assets the project references that are not on disk (headless sessions only keep references). */
    val missingReferences: List<String> get() = engine.assetsManager.missingReferences

    fun scene(name: String): Scene =
        scenes.firstOrNull { it.name == name } ?: throw OpFailure("Scene '$name' not found (open: ${scenes.joinToString { it.name }})")

    /** [path] is `Parent/Child`, names from the scene root. */
    fun entity(scene: Scene, path: String): GameObject = path.split('/').fold(scene as GameObject) { node, name ->
        node.children.firstOrNull { it.name == name } ?: throw OpFailure("Entity '$path' not found in scene '${scene.name}'")
    }

    /** Runs [command] on the history; a command that reports failure becomes an [OpFailure]. */
    fun execute(command: Command) {
        trackOpened()
        try {
            undoRedo.executeCommand(command)
        } finally {
            trackOpened()
        }
        if (command is ExecutionTrackedCommand && !command.wasSuccessful()) {
            throw OpFailure(command.getFailureReason() ?: "${command.getDisplayName()} failed")
        }
    }

    /**
     * Each open scene's file text as this session last read or wrote it, so [save] writes only the scenes it changed
     *: rewriting the others from their load-time copy would drop another session's edits to them.
     */
    private val savedScenes = IdentityHashMap<Scene, String>()
    private var savedProject: Project? = null
    private var savedProjectText: String? = null

    private fun encode(scene: Scene): String? =
        runCatching { engine.serializer.encodeFile(FileKind.SCENE, scene) }.getOrNull()

    private fun encode(project: Project): String? =
        runCatching { engine.serializer.encodeFile(FileKind.PROJECT, project) }.getOrNull()

    /**
     * Records the text of scenes (and the project) opened since the last call, as they are now. A scene a command
     * opens and marks dirty (a new scene) has no record, so [save] writes it.
     */
    private fun trackOpened() {
        val open = scenes
        savedScenes.keys.retainAll(open.toSet())
        open.forEach { scene ->
            if (scene !in savedScenes && !scene.isDirty) encode(scene)?.let { savedScenes[scene] = it }
        }
        val project = projects.currentProject
        if (project !== savedProject) {
            savedProject = project
            savedProjectText = project?.takeUnless { projects.isProjectDirty }?.let(::encode)
        }
    }

    /** Scenes this session changed since it opened or last saved them: dirty, new, or not the text it read. */
    val changedScenes: List<Scene>
        get() {
            trackOpened()
            return scenes.filter { it.isDirty || savedScenes[it].let { saved -> saved == null || saved != encode(it) } }
        }

    private val projectChanged: Boolean
        get() {
            trackOpened()
            val project = projects.currentProject ?: return false
            return projects.isProjectDirty || savedProjectText.let { it == null || it != encode(project) }
        }

    fun undo(): Boolean = undoRedo.undo()

    fun redo(): Boolean {
        val before = undoRedo.getRedoCount()
        undoRedo.redo()
        return undoRedo.getRedoCount() < before
    }

    /**
     * Writes the scenes this session changed ([changedScenes]) and the project file when it changed, with the editor's
     * own save commands. Scenes it did not change stay as they are on disk, so two sessions editing different scenes
     * of one project keep both edits.
     */
    fun save() {
        val changed = changedScenes
        val writeProject = projectChanged
        changed.forEach { scene ->
            execute(SaveSceneCommand(scene, projects, engine.sceneManager))
            encode(scene)?.let { savedScenes[scene] = it } ?: savedScenes.remove(scene)
        }
        if (writeProject) {
            execute(SaveProjectCommand(projects))
            savedProject = projects.currentProject
            savedProjectText = savedProject?.let(::encode)
        }
        savedUndoCount = undoRedo.getUndoCount()
    }

    private var headlessPhysics: SystemManager? = null
    private var physicsScene: Scene? = null

    /**
     * Physics queries on [scene]'s colliders. The editor's engine has a physics world, which holds the open scene; a
     * headless session builds its own world ([headlessPhysicsSystems], no debug renderer) on first use and keeps it,
     * loading [scene] into it and stepping one edit-mode frame so it follows the edits made since.
     */
    fun physicsQueries(scene: Scene): ScenePhysicsQueries {
        engine.systemManager.getSystem<PhysicsSystem>()?.let { physics ->
            if (scene !== engine.sceneManager.currentScene) throw OpFailure("Scene '${scene.name}' is not the open scene: switch to it first")
            return physics.queries
        }
        val systems = headlessPhysics ?: headlessPhysicsSystems().also { headlessPhysics = it }
        if (physicsScene !== scene) {
            systems.loadScene(scene)
            physicsScene = scene
        }
        systems.update(systems.fixedTimeStep)
        return systems.getSystem<PhysicsSystem>()!!.queries
    }

    private var renderHost: RenderHost? = null

    /** The session's render host, opened on first use and kept until [close]. */
    fun renderHost(): RenderHost = renderHost ?: run {
        val factory = renderHostFactory ?: throw OpFailure("Pixel operations are not available in this session: run them from the skate CLI or the MCP server")
        factory().also { renderHost = it }
    }

    /** Encodes `scene.record`'s mp4: ffmpeg from the PATH; tests set a fake. */
    var videoEncoder: VideoEncoder = FfmpegEncoder()

    /** Runs the game for `project.play` (a child process); null in a session that cannot play it (the editor's own). */
    var gamePlayer: GamePlayer? = null

    /**
     * The project's game module (`Code/`): a headless session loads it at project open
     * ([attachCodeModule]); null while no project is open or in a session that does not host one.
     */
    var moduleHost: ProjectModuleHost? = null
        internal set

    /**
     * Why the module's code does not build or load now: set when the project opens and by `code.build`, empty once it
     * builds. Not the host's `lastErrors`, which a build back to the loaded module leaves as they were.
     */
    var codeErrors: List<ScriptError> = emptyList()
        internal set

    private var moduleErrorRun: MutableList<ScriptError>? = null

    /** A module error ([ProjectModuleHost]'s `onError`): logged, and collected while [collectModuleErrors] runs. */
    fun moduleError(error: ScriptError) {
        moduleErrorRun?.add(error)
        engine.logger.log(error.toString(), LogLevel.ERROR, source = "game")
    }

    /** Runs [block] and returns its result with the module errors reported meanwhile. */
    fun <T> collectModuleErrors(block: () -> T): Pair<T, List<ScriptError>> {
        val errors = ArrayList<ScriptError>().also { moduleErrorRun = it }
        try {
            return block() to errors.toList()
        } finally {
            moduleErrorRun = null
        }
    }

    private var playEngine: HeadlessPlayEngine? = null

    /**
     * The headless engine `scene.run` plays on, opened on first use with the session's project file and kept until
     * [close] (reopened when another project is open). Its project is the file on disk; scenes come from the session.
     */
    fun playEngine(): HeadlessPlayEngine {
        val file = projectFile
        playEngine?.let { if (it.projectFile == file) return it else closePlayEngine() }
        return HeadlessPlayEngine(file, engine.logger).also { playEngine = it }
    }

    private fun closePlayEngine() {
        playEngine?.let { runCatching { it.close() } }
        playEngine = null
    }

    /**
     * Closes the session and its project without saving: only [save] writes files, so a dry run, a failed batch or
     * an MCP `project_close` with discard leaves the scenes on disk as they were.
     */
    fun close() {
        renderHost?.let { host -> runCatching { host.close() } }
        renderHost = null
        closePlayEngine()
        if (projects.hasProject()) projects.closeProject(saveDirtyScenes = false)
        headlessPhysics?.destroy()
        headlessPhysics = null
        physicsScene = null
    }
}
