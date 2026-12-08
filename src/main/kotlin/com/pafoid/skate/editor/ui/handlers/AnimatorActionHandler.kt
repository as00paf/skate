package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.animation.AnimatorControllerCatalog
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.commands.objects.SetAnimatorControllerCommand
import com.pafoid.skate.editor.commands.editor.ToggleIkDebugCommand
import com.pafoid.skate.editor.commands.objects.CreateIkTargetCommand
import com.pafoid.skate.editor.commands.objects.SetAnimatorLodCommand
import com.pafoid.skate.editor.commands.objects.SetAnimatorMaskCommand
import com.pafoid.skate.editor.commands.objects.SetAnimatorRootMotionCommand
import com.pafoid.skate.editor.events.AnimatorAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.SystemManager

class AnimatorActionHandler(
    eventSystem: EventSystem,
    undoRedoManager: UndoRedoManager,
    logger: LoggerService,
    gameObjectManager: GameObjectManager? = null,
    systemManager: SystemManager? = null,
) {
    init {
        val catalog = AnimatorControllerCatalog.shared
        eventSystem.subscribe<ProjectEvent.Opened> { catalog.projectRoot = it.project.getProjectFile().absoluteFile.parentFile }
        eventSystem.subscribe<ProjectEvent.Created> { catalog.projectRoot = it.project.getProjectFile().absoluteFile.parentFile }
        eventSystem.subscribe<ProjectEvent.Closed> { catalog.projectRoot = null }
        eventSystem.subscribe<AnimatorAction.SetController> { event ->
            val command = SetAnimatorControllerCommand(event.animator, event.path, logger)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<AnimatorAction.SetMask> { event ->
            val command = SetAnimatorMaskCommand(event.animator, event.mask)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<AnimatorAction.CreateIkTarget> { event ->
            val objects = gameObjectManager ?: return@subscribe
            val command = CreateIkTargetCommand(event.setup, event.chainName, objects)
            if (command.isNoOp) logger.log("No IK target created: '${event.chainName}' has no bones on this rig", LoggerService.LogLevel.WARN, "editor")
            else undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<AnimatorAction.ToggleIkDebug> {
            systemManager?.let { undoRedoManager.executeCommand(ToggleIkDebugCommand(it)) }
        }
        eventSystem.subscribe<AnimatorAction.SetRootMotion> { event ->
            val command = SetAnimatorRootMotionCommand(event.animator, event.settings)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
        eventSystem.subscribe<AnimatorAction.SetLod> { event ->
            val command = SetAnimatorLodCommand(event.animator, event.lod)
            if (!command.isNoOp) undoRedoManager.executeCommand(command)
        }
    }
}
