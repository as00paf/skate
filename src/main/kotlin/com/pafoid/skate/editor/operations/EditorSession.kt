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
import java.util.concurrent.ConcurrentLinkedQueue

class EditorSession(
    val engine: Engine,
    val projects: ProjectManager,
    val undoRedo: UndoRedoManager,
    private val renderHostFactory: (() -> RenderHost)? = null,
    private val savesOnlyChanges: Boolean = false,
    val viewport: ViewportAspectStore = MemoryViewportAspectStore(),
) {
    var toast: (message: String, error: Boolean) -> Unit = { _, _ -> }

    val disk = DiskChanges(this)

    private val writeResults = ConcurrentLinkedQueue<() -> Unit>()

    init {
        if (savesOnlyChanges) engine.sceneManager.mainThreadPoster = { writeResults += it }
    }

    private var savedUndoCount = undoRedo.getUndoCount()

    val project: Project get() = projects.currentProject ?: throw OpFailure("No project is open")

    val projectFile: File get() = File(project.projectPath).absoluteFile

    fun runProject(): Project = project.copyForRun(engine.serializer)

    val scenes: List<Scene> get() = engine.sceneManager.openScenes.toList()

    val hasChanges: Boolean get() = undoRedo.getUndoCount() != savedUndoCount || projects.isProjectDirty

    val missingReferences: List<String> get() = engine.assetsManager.missingReferences.distinct()

    fun scene(name: String): Scene {
        val named = scenes.filter { it.name == name }
        named.singleOrNull()?.let { return it }
        if (named.isEmpty()) {
            return scenes.firstOrNull { scenePath(it) == name.replace('\\', '/') }
                ?: throw OpFailure("Scene '$name' not found (open: ${scenes.joinToString(transform = ::sceneRef)})")
        }
        val files = named.joinToString { scenePath(it) ?: it.name }
        throw OpFailure("${named.size} open scenes are called '$name', name one by its file: $files")
    }

    fun sceneRef(scene: Scene): String =
        if (scenes.none { it !== scene && it.name == scene.name }) scene.name else scenePath(scene) ?: scene.name

    private fun scenePath(scene: Scene): String? {
        val file = (scene.prefabSource?.file ?: scene.sourceFile)?.absoluteFile?.normalize() ?: return null
        val root = projects.getProjectDirectory()?.absoluteFile?.normalize()
        return (if (root != null && file.startsWith(root)) file.relativeTo(root) else file).invariantSeparatorsPath
    }

    fun entity(scene: Scene, path: String): GameObject = path.split('/').fold(scene as GameObject) { node, name ->
        node.children.firstOrNull { it.name == name } ?: throw OpFailure("Entity '$path' not found in scene '${scene.name}'")
    }

    fun pathOf(go: GameObject): String =
        generateSequence(go) { it.parent }.takeWhile { it !is Scene }.map { it.name }.toList().asReversed()
            .joinToString("/")

    fun copyOf(go: GameObject): GameObject =
        go.copy(engine.serializer).also(engine.sceneManager::resolveReferences)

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
        if (errorTitleKey == null) toast(message.ifBlank { "${op.id} failed" }, true)
    }

    private val savedScenes = IdentityHashMap<Scene, ByteArray>()
    private var savedProject: Project? = null
    private var savedProjectDigest: ByteArray? = null

    private fun digest(scene: Scene): ByteArray? =
        runCatching { sha256(engine.serializer.encodeFile(FileKind.SCENE, scene)) }.getOrNull()

    private fun digest(project: Project): ByteArray? =
        runCatching { sha256(engine.serializer.encodeFile(FileKind.PROJECT, project)) }.getOrNull()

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

    val changedScenes: List<Scene>
        get() {
            if (!savesOnlyChanges) return scenes
            settleWrites()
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

    fun save(waitForFiles: Boolean = savesOnlyChanges) {
        val changed = changedScenes
        val writeProject = projectChanged
        changed.forEach { scene ->
            disk.writeScene(scene) {
                execute(SaveSceneCommand(scene, projects, engine.sceneManager))
                if (savesOnlyChanges) digest(scene)?.let { savedScenes[scene] = it } ?: savedScenes.remove(scene)
            }
        }
        if (waitForFiles) finishWrites(changed)
        if (writeProject) {
            disk.writeProject {
                execute(SaveProjectCommand(projects))
                if (savesOnlyChanges) {
                    savedProject = projects.currentProject
                    savedProjectDigest = savedProject?.let(::digest)
                }
            }
        }
        savedUndoCount = undoRedo.getUndoCount()
    }

    internal fun finishHeadlessWrites(written: List<Scene>) {
        if (savesOnlyChanges) finishWrites(written)
    }

    private fun settleWrites() {
        engine.sceneManager.flushSaves()
        while (true) writeResults.poll()?.invoke() ?: break
    }

    internal fun finishWrites(written: List<Scene>) {
        val failed = written.mapNotNull(engine.sceneManager::awaitSave)
        settleWrites()
        if (failed.isNotEmpty()) {
            throw OpFailure("Could not write ${failed.joinToString("; ")}", "error.save_scene.title")
        }
    }

    private var headlessPhysics: SystemManager? = null
    private var physicsScene: Scene? = null

    fun physicsQueries(scene: Scene): ScenePhysicsQueries {
        engine.systemManager.getSystem<PhysicsSystem>()?.let { physics ->
            if (scene !== engine.sceneManager.currentScene) throw OpFailure("Scene '${scene.name}' is not the open scene: switch to it first")
            return physics.queries
        }
        val systems = headlessPhysics
            ?: headlessPhysicsSystems { engine.logger.log(it, LogLevel.ERROR) }.also { headlessPhysics = it }
        if (physicsScene !== scene) {
            systems.loadScene(scene)
            physicsScene = scene
        }
        systems.update(systems.fixedTimeStep)
        val physics = systems.getSystem<PhysicsSystem>()
        return checkNotNull(physics) { "The headless physics systems have no PhysicsSystem" }.queries
    }

    private var renderHost: RenderHost? = null

    fun renderHost(): RenderHost {
        val host = renderHost ?: run {
            val factory = renderHostFactory ?: throw OpFailure("Pixel operations are not available in this session: run them from the skate CLI or the MCP server")
            factory().also { renderHost = it }
        }
        if (playEngine != null) playEngine().restartOnline()
        return host
    }

    var videoEncoder: VideoEncoder = FfmpegEncoder()

    var gamePlayer: GamePlayer? = null

    var moduleHost: ProjectModuleHost? = null
        internal set

    var codeErrors: List<ScriptError> = emptyList()
        internal set

    private var moduleErrorRun: MutableList<ScriptError>? = null

    fun moduleError(error: ScriptError) {
        moduleErrorRun?.add(error)
        engine.logger.log(error.toString(), LogLevel.ERROR, source = "game")
    }

    fun <T> collectModuleErrors(block: () -> T): Pair<T, List<ScriptError>> {
        val errors = ArrayList<ScriptError>().also { moduleErrorRun = it }
        try {
            return block() to errors.toList()
        } finally {
            moduleErrorRun = null
        }
    }

    var uiHost: EditorUiHost? = null

    private var playEngine: HeadlessPlayEngine? = null

    var online: HeadlessOnline? = null

    fun playEngine(): HeadlessPlayEngine {
        val project = runProject()
        if (playEngine?.let { it.canPlay(project) && it.online == online } == false) closePlayEngine()
        playEngine?.let { play ->
            play.use(project)
            return play
        }
        return HeadlessPlayEngine(project, engine.logger, online).also { playEngine = it }
    }

    private fun closePlayEngine() {
        playEngine?.let { runCatching { it.close() } }
        playEngine = null
    }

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
