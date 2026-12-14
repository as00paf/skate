package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EngineWiring
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.game.player.SkateGameplay
import java.io.File

/**
 * Opens [project] (a `.skateproject` file or its folder) with the editor's own [ProjectManager], with no window, GL
 * or ImGui: assets stay path references. [console] takes the engine's log output, so a tool can keep its stdout for
 * results.
 */
fun headlessEditorSession(project: File, console: ((String, LogLevel) -> Unit)? = null): EditorSession {
    val file = findProjectFile(project)
    val session = emptyHeadlessEditorSession(console)
    if (!session.projects.openProjectFile(file)) {
        session.close()
        throw OpFailure(session.projects.lastError ?: "Could not open ${file.path}")
    }
    return session
}

/**
 * A headless session with no project open yet, for the operations that open one (`project.create`, `project.load`),
 * as the editor starts before a project is chosen.
 */
fun emptyHeadlessEditorSession(console: ((String, LogLevel) -> Unit)? = null): EditorSession {
    // As the editor's and the player's main do, before anything reads a scene: the game's components (the skater's
    // SkateStateComponent) join the serializer, and its action presets join the input system built below.
    SkateGameplay.register()
    val engine = Engine(referenceOnlyAssets = true)
    console?.let { engine.logger.consoleSink = it }
    val projects = ProjectManager(engine)
    val undoRedo = UndoRedoManager(engine.eventSystem, engine.logger)
    // Before a project opens, so opening applies the project's bindings and loads its actions into it.
    engine.systemManager.addSystem(headlessInputSystem(engine))
    return EditorSession(engine, projects, undoRedo)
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
        return path.listFiles { f -> f.isFile && f.extension in extensions }?.minByOrNull { it.name }?.absoluteFile
            ?: throw OpFailure("No .skateproject file found in ${path.path}")
    }
    if (!path.isFile) throw OpFailure("Project not found: ${path.path}")
    return path.absoluteFile
}
