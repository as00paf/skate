package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.animation.AnimatorControllerCatalog
import com.pafoid.skate.editor.commands.editor.ToggleIkDebugCommand
import com.pafoid.skate.editor.events.AnimatorAction
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.operations.AnimationOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpTargets.runInEditorSession
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager

/** The Animator inspector: each edit runs its animation operation on the editor's session. */
class AnimatorActionHandler(
    eventSystem: EventSystem,
    session: EditorSession,
    systemManager: SystemManager? = null,
) {
    init {
        val catalog = AnimatorControllerCatalog.shared
        eventSystem.subscribe<ProjectEvent.Opened> { catalog.projectRoot = it.project.getProjectFile().absoluteFile.parentFile }
        eventSystem.subscribe<ProjectEvent.Created> { catalog.projectRoot = it.project.getProjectFile().absoluteFile.parentFile }
        eventSystem.subscribe<ProjectEvent.Closed> { catalog.projectRoot = null }
        eventSystem.subscribe<AnimatorAction.SetController> { event ->
            AnimationOps.setController.runInEditorSession(session, AnimationOps.SetController(Ref.live(event.animator), event.path))
        }
        eventSystem.subscribe<AnimatorAction.SetMask> { event ->
            AnimationOps.setMask.runInEditorSession(session, AnimationOps.AnimatorValue(Ref.live(event.animator), event.mask))
        }
        eventSystem.subscribe<AnimatorAction.CreateIkTarget> { event ->
            AnimationOps.createIkTarget.runInEditorSession(session, AnimationOps.IkTarget(Ref.live(event.setup), event.chainName))
        }
        eventSystem.subscribe<AnimatorAction.ToggleIkDebug> {
            systemManager?.let { session.undoRedo.executeCommand(ToggleIkDebugCommand(it)) }
        }
        eventSystem.subscribe<AnimatorAction.SetRootMotion> { event ->
            AnimationOps.setRootMotion.runInEditorSession(session, AnimationOps.AnimatorValue(Ref.live(event.animator), event.settings))
        }
        eventSystem.subscribe<AnimatorAction.SetLod> { event ->
            AnimationOps.setLod.runInEditorSession(session, AnimationOps.AnimatorValue(Ref.live(event.animator), event.lod))
        }
    }
}
