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

/**
 * Opens [project] (a `.skateproject` file or its folder) with the editor's own [ProjectManager], with no window, GL
 * or ImGui: assets stay path references. [console] takes the engine's log output, so a tool can keep its stdout for
 * results.
 */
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

/**
 * A headless session with no project open yet, for the operations that open one (`project.create`, `project.load`),
 * as the editor starts before a project is chosen. Pixel operations open [renderHost] on first use (by default a
 * [GlRenderHost] whose engine logs to [console] too; tests pass a fake); `project.play` runs the game through a
 * [ProcessGamePlayer].
 */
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
    // Before a project opens, so opening applies the project's bindings and loads its actions into it.
    engine.systemManager.addSystem(headlessInputSystem(engine))
    val host = renderHost ?: { GlRenderHost(console) }
    return EditorSession(engine, projects, undoRedo, host, savesOnlyChanges = true).also {
        it.gamePlayer = ProcessGamePlayer()
        // ctx.leaderboards in scene.run: the local board, or the test service SKATE_ONLINE_URL names.
        it.online = HeadlessOnline()
        attachCodeModule(it)
    }
}

/** The engine's game string tables (HUD, showcase, binding names), from [EngineRoot], not the working directory. */
internal fun gameStringsDir(): File = File(EngineRoot.dir, GAME_STRINGS)

/**
 * Loads the engine's game text into [engine]'s game strings, as the editor does for its viewport, so runtime UI shows
 * text, not raw keys, from any working directory (an installed `skate`, a project folder; CLI-31). Opening a project
 * then layers its own `Assets/strings.properties` over them.
 */
internal fun loadGameStrings(engine: Engine): Boolean = engine.gameStrings.addStrings(gameStringsDir().path)

/** One compiler per process: its warm-up (seconds) and classpath fingerprint are paid once by a long-lived MCP server. */
internal val sharedCodeCompiler: ProjectCodeCompiler by lazy { ProjectCodeCompiler() }

/**
 * Loads the project's game module (`Code/`) when a project opens, as the editor does, and releases it when the project
 * closes. The scenes are open by then: the module's components, read as missing types, are restored in place.
 * Compile and load errors are logged and kept in [EditorSession.codeErrors] (`code.status`, `scene.run`).
 */
internal fun attachCodeModule(session: EditorSession) {
    val engine = session.engine
    fun open(project: Project) {
        session.moduleHost?.close()
        val host = ProjectModuleHost(project.getProjectDirectory().absoluteFile, engine.serializer, session::moduleError, sharedCodeCompiler)
        session.moduleHost = host
        session.codeErrors = (host.load(session.scenes) as? ProjectModuleHost.LoadResult.Failed)?.errors.orEmpty()
    }
    // A created project is opened too, but announced as Created.
    engine.eventSystem.subscribe<ProjectEvent.Opened> { open(it.project) }
    engine.eventSystem.subscribe<ProjectEvent.Created> { open(it.project) }
    engine.eventSystem.subscribe<ProjectEvent.Closed> {
        session.moduleHost?.close()
        session.moduleHost = null
        session.codeErrors = emptyList()
    }
}

/**
 * The engine's input system with its built-in actions (UI navigation, character, interaction and the registered
 * presets), as `Engine.initializeSystems` builds it, but with no window or devices: binding and project-action edits
 * (`input.editBindings`, `input.editProjectActions`) run on its action map.
 */
internal fun headlessInputSystem(engine: Engine): InputSystem = engine.createInputSystem().also { input ->
    CharacterActions.register(input.actionMap)
    EngineWiring.registerInteraction()
    ActionPresets.applyTo(input.actionMap)
}

/**
 * A physics world with no window or GL (no debug renderer), for the operations that query the scene's colliders
 * (`navigation.bake`): transforms and physics on their own [SystemManager], started, with no scene loaded yet.
 */
internal fun headlessPhysicsSystems(): SystemManager {
    NativeLibraryLoader().loadNativeLibrary()
    val physics = PhysicsSystem(debugRenderer = null)
    return SystemManager().apply {
        addSystem(TransformSystem())
        addSystem(physics)
        addSystem(PhysicsFrameSystem(physics))
        start()
    }
}

/** [path] itself, or the project file in the folder [path]. */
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
