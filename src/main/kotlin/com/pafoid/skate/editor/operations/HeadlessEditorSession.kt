package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.capture.GlRenderHost
import com.pafoid.skate.editor.capture.ProcessGamePlayer
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.systems.savedEditorSettings
import com.pafoid.skate.engine.assets.Assets.Strings.GAME_STRINGS
import com.pafoid.skate.engine.assets.defaults.EngineRoot
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EngineWiring
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.scripting.modules.ProjectCodeCompiler
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import java.io.File

fun headlessEditorSession(
    project: File,
    renderHost: (() -> RenderHost)? = null,
    console: ((String, LogLevel) -> Unit)? = null,
): EditorSession {
    val file = findProjectFile(project)
    val session = emptyHeadlessEditorSession(renderHost, console)
    if (!session.projects.openProjectFile(file)) {
        session.close()
        throw OpFailure(session.projects.lastError ?: "Could not open ${file.path}")
    }
    return session
}

fun emptyHeadlessEditorSession(
    renderHost: (() -> RenderHost)? = null,
    console: ((String, LogLevel) -> Unit)? = null,
): EditorSession {
    val engine = Engine(referenceOnlyAssets = true)
    console?.let { engine.logger.consoleSink = it }
    loadGameStrings(engine)
    val projects = ProjectManager(engine)
    projects.importCacheBudget = { savedEditorSettings(engine.serializer).importCacheMaxBytes }
    val undoRedo = UndoRedoManager(engine.eventSystem, engine.logger)
    engine.systemManager.addSystem(headlessInputSystem(engine))
    val host = renderHost ?: { GlRenderHost(console) }
    return EditorSession(engine, projects, undoRedo, host, savesOnlyChanges = true).also {
        it.gamePlayer = ProcessGamePlayer()
        it.online = HeadlessOnline()
        it.disk.refusal = DiskRefusal.NAME_OPERATIONS
        attachCodeModule(it)
    }
}

internal fun gameStringsDir(): File = File(EngineRoot.dir, GAME_STRINGS)

internal fun loadGameStrings(engine: Engine): Boolean = engine.gameStrings.addStrings(gameStringsDir().path)

internal val sharedCodeCompiler: ProjectCodeCompiler by lazy { ProjectCodeCompiler() }

internal fun attachCodeModule(session: EditorSession) {
    val engine = session.engine
    fun open(project: Project) {
        session.moduleHost?.close()
        val host = ProjectModuleHost(project.getProjectDirectory().absoluteFile, engine.serializer, session::moduleError, sharedCodeCompiler)
        session.moduleHost = host
        session.codeErrors = (host.load(session.scenes) as? ProjectModuleHost.LoadResult.Failed)?.errors.orEmpty()
    }
    engine.eventSystem.subscribe<ProjectEvent.Opened> { open(it.project) }
    engine.eventSystem.subscribe<ProjectEvent.Created> { open(it.project) }
    engine.eventSystem.subscribe<ProjectEvent.Closed> {
        session.moduleHost?.close()
        session.moduleHost = null
        session.codeErrors = emptyList()
    }
}

internal fun headlessInputSystem(engine: Engine): InputSystem = engine.createInputSystem().also { input ->
    CharacterActions.register(input.actionMap)
    EngineWiring.registerInteraction()
    ActionPresets.applyTo(input.actionMap)
}

internal fun headlessPhysicsSystems(report: (String) -> Unit): SystemManager {
    NativeLibraryLoader().loadNativeLibrary()
    val physics = PhysicsSystem(debugRenderer = null, report = report)
    return SystemManager().apply {
        addSystem(TransformSystem())
        addSystem(physics)
        addSystem(PhysicsFrameSystem(physics))
        start()
    }
}

fun findProjectFile(path: File): File {
    val extensions = FileType.PROJECT_FILE.extensions
    if (path.isDirectory) {
        return path.listFiles { f -> f.isFile && f.extension in extensions }?.minByOrNull { it.name }
            ?.absoluteFile?.normalize()
            ?: throw OpFailure("No .skateproject file found in ${path.path}")
    }
    if (!path.isFile) throw OpFailure("Project not found: ${path.path}")
    return path.absoluteFile.normalize()
}
