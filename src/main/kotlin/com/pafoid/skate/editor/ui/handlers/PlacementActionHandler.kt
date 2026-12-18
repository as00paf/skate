package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.scene.AlignAlongPathCommand
import com.pafoid.skate.editor.commands.scene.ArrayCommand
import com.pafoid.skate.editor.commands.scene.DropToSurfaceCommand
import com.pafoid.skate.editor.events.PlacementAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject

/**
 * Runs the placement tools on the current scene, each as one undo step. The `scene.array` and `scene.dropToSurface`
 * operations (CLI-36) will run the same commands.
 */
class PlacementActionHandler(eventSystem: EventSystem, private val session: EditorSession) {
    private val engine = session.engine
    private val strings = engine.stringManager

    init {
        eventSystem.subscribe<PlacementAction.Array> { event ->
            val scene = engine.sceneManager.currentScene ?: return@subscribe
            if (event.targets.isEmpty() || event.step.count < 1) return@subscribe
            // A serialized copy holds model paths only: resolving loads the meshes, as a paste does.
            val copy = { go: GameObject -> go.copy(engine.serializer).also(engine.sceneManager::resolveReferences) }
            val command = ArrayCommand(event.targets, event.step, scene, engine.gameObjectManager, copy)
            run(command)
            report("placement.log.array", command.copies.size)
        }
        eventSystem.subscribe<PlacementAction.DropToSurface> { event ->
            val scene = engine.sceneManager.currentScene ?: return@subscribe
            val command = DropToSurfaceCommand.plan(scene, event.targets)
            if (command.moved > 0) run(command)
            report("placement.log.drop", command.moved)
            if (command.missed.isNotEmpty()) {
                report("placement.log.drop_missed", command.missed.joinToString { it.name }, level = LogLevel.WARN)
            }
        }
        eventSystem.subscribe<PlacementAction.AlignAlongPath> { event ->
            val command = AlignAlongPathCommand.plan(event.targets, event.points, event.faceAlong)
            if (command == null) {
                report("placement.log.path_empty", level = LogLevel.WARN)
                return@subscribe
            }
            run(command)
            report("placement.log.path", command.moved)
        }
    }

    private fun run(command: Command) {
        session.execute(command)
        engine.sceneManager.currentScene?.isDirty = true
    }

    private fun report(key: String, vararg args: Any, level: LogLevel = LogLevel.INFO) {
        engine.logger.logEditor(strings.getString(key, *args), level)
    }
}
