package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.editor.commands.project.SaveProjectCommand
import com.pafoid.skate.editor.commands.project.SaveSceneCommand
import com.pafoid.skate.editor.settings.MemoryViewportAspectStore
import com.pafoid.skate.editor.settings.ViewportAspectStore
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
import java.security.MessageDigest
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
    /**
     * True: [save] writes only the scenes and project file this session changed (CLI and MCP sessions, which share
     * the project's files with other sessions). False (the editor's own session, which saves through its
     * [ProjectManager]): nothing is tracked and [save] writes every open scene.
     */
    private val savesOnlyChanges: Boolean = false,
    /** The viewport's aspect preview: the editor's settings in the editor, this session's own for the CLI and MCP. */
    val viewport: ViewportAspectStore = MemoryViewportAspectStore(),
) {
    var toast: (String) -> Unit = {}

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

    /** [go]'s `Parent/Child` path from its scene, as [entity] and `--entity` take it. */
    fun pathOf(go: GameObject): String =
        generateSequence(go) { it.parent }.takeWhile { it !is Scene }.map { it.name }.toList().asReversed()
            .joinToString("/")

    /** Runs [command] on the history; a command that reports failure becomes an [OpFailure]. */
    fun execute(command: Command) {
        if (savesOnlyChanges) trackOpened()
        undoRedo.executeCommand(command)
        if (command is ExecutionTrackedCommand && !command.wasSuccessful()) {
            val reason = command.getFailureReason() ?: "${command.getDisplayName()} failed"
            throw OpFailure(reason, (command as? ReportsFailure)?.errorTitleKey)
        }
    }

    fun <A> run(op: Operation<A>, args: A): OpResult {
        val result = try {
            op.run(this, args)
        } catch (e: OpFailure) {
            report(op, e.message.orEmpty(), e.errorTitleKey)
            return OpResult.Failed(e.message.orEmpty())
        }
        if (result is OpResult.Failed) report(op, result.message, errorTitleKey = null)
        return result
    }

    private fun report(op: Operation<*>, message: String, errorTitleKey: String?) {
        engine.logger.log("${op.id}: $message", LogLevel.WARN)
        if (errorTitleKey == null) toast(message.ifBlank { "${op.id} failed" })
    }

    /**
     * A digest of each open scene's file text as this session last read or wrote it, so [save] writes only the scenes
     * it changed: rewriting the others from their load-time copy would drop another session's edits to them. Digests,
     * not texts: a session keeps 32 bytes per scene, however large the scene.
     */
    private val savedScenes = IdentityHashMap<Scene, ByteArray>()
    private var savedProject: Project? = null
    private var savedProjectDigest: ByteArray? = null

    private fun digest(scene: Scene): ByteArray? =
        runCatching { sha256(engine.serializer.encodeFile(FileKind.SCENE, scene)) }.getOrNull()

    private fun digest(project: Project): ByteArray? =
        runCatching { sha256(engine.serializer.encodeFile(FileKind.PROJECT, project)) }.getOrNull()

    /**
     * Records the scenes (and the project) not recorded yet, as they are now, before a command can change them, and
     * returns the scenes it recorded. Nothing is encoded after a command: a scene a command opens is recorded before
     * the next command (or at [save], unchanged), and one it creates is dirty, so [save] writes it. Opening a project
     * and exporting it thus encodes nothing.
     */
    private fun trackOpened(): Set<Scene> {
        val open = scenes
        savedScenes.keys.retainAll(open.toSet())
        val recorded = HashSet<Scene>()
        open.forEach { scene ->
            if (scene in savedScenes || scene.isDirty) return@forEach
            digest(scene)?.let {
                savedScenes[scene] = it
                recorded += scene
            }
        }
        val project = projects.currentProject
        if (project !== savedProject) {
            savedProject = project
            savedProjectDigest = project?.takeUnless { projects.isProjectDirty }?.let(::digest)
        }
        return recorded
    }

    /** Scenes this session changed since it opened or last saved them: dirty, new, or not the text it read. */
    val changedScenes: List<Scene>
        get() {
            if (!savesOnlyChanges) return scenes
            val recorded = trackOpened()
            return scenes.filter { scene ->
                scene.isDirty || (scene !in recorded && !savedScenes[scene].contentEquals(digest(scene)))
            }
        }

    private val projectChanged: Boolean
        get() {
            val project = projects.currentProject ?: return false
            if (!savesOnlyChanges) return true
            val untracked = savedProject !== project
            trackOpened()
            if (projects.isProjectDirty) return true
            if (untracked) return savedProjectDigest == null
            return savedProjectDigest.let { it == null || !it.contentEquals(digest(project)) }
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
            if (savesOnlyChanges) digest(scene)?.let { savedScenes[scene] = it } ?: savedScenes.remove(scene)
        }
        if (writeProject) {
            execute(SaveProjectCommand(projects))
            if (savesOnlyChanges) {
                savedProject = projects.currentProject
                savedProjectDigest = savedProject?.let(::digest)
            }
        }
        if (savesOnlyChanges) engine.sceneManager.flushSaves()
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

    /** For one capture: its scripts share [playEngine]'s online client, so its local board is emptied first. */
    fun renderHost(): RenderHost {
        val host = renderHost ?: run {
            val factory = renderHostFactory ?: throw OpFailure("Pixel operations are not available in this session: run them from the skate CLI or the MCP server")
            factory().also { renderHost = it }
        }
        playEngine?.restartOnline()
        return host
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

    /** The running editor's Play and menus; null (CLI and MCP sessions): operations use the headless equivalents. */
    var uiHost: EditorUiHost? = null

    private var playEngine: HeadlessPlayEngine? = null

    /**
     * The online client of [playEngine]'s runs (`ctx.leaderboards`); null (the editor's own session): runs
     * start none and leave the editor's Play client alone. The CLI and MCP sessions set it; a change takes effect
     * with the next run.
     */
    var online: HeadlessOnline? = null

    /**
     * The headless engine `scene.run` plays on, opened on first use with the session's project file and kept until
     * [close] (reopened when another project is open). Its project is the file on disk; scenes come from the session.
     */
    fun playEngine(): HeadlessPlayEngine {
        val file = projectFile
        playEngine?.let { if (it.projectFile == file && it.online == online) return it else closePlayEngine() }
        return HeadlessPlayEngine(file, engine.logger, online).also { playEngine = it }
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

fun <A> Operation<A>.runInEditor(session: EditorSession, args: A): OpResult = session.run(this, args)

private fun sha256(text: String): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
