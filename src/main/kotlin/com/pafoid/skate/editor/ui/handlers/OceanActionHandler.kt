package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.OceanAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.LookOps
import com.pafoid.skate.editor.operations.runFromEditor
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.CameraComponent

class OceanActionHandler(
    eventSystem: EventSystem,
    private val session: EditorSession,
    private val sceneManager: SceneManager,
    /** The editor's viewport camera, raised with the scene's so the sea shows past 1 km while editing. */
    private val viewportCamera: () -> CameraComponent?,
) {
    init {
        eventSystem.subscribe<OceanAction.RaiseDrawDistance> {
            LookOps.raiseFarPlane.runFromEditor(session, LookOps.FarPlane(scene = sceneManager.currentScene, extraCameras = listOf(viewportCamera())))
        }
    }
}
