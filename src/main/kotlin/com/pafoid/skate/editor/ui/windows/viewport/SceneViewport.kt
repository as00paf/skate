package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.gizmos.ViewportFraming
import com.pafoid.skate.editor.gizmos.WorldTextBounds
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.systems.GizmoSystem
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.ViewportControls
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.CameraAction
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f

class SceneViewport(
    private val engine: Engine,
    private val editorCamera: EditorCamera,
    private val viewportRenderer: ViewportRenderer,
    private val gizmoSystem: GizmoSystem,
) : ViewportControls, EditorService {
    private val sceneManager = engine.sceneManager
    private val logger = engine.logger
    private val onPlaying: (EngineAction.SetRuntimePlaying) -> Unit = { followPlay(it.playing) }

    override fun start() {
        engine.eventSystem.subscribe(EngineAction.SetRuntimePlaying::class, onPlaying)
        EditorViews.viewport = this
    }

    override fun close() {
        engine.eventSystem.unsubscribe(EngineAction.SetRuntimePlaying::class, onPlaying)
        if (EditorViews.viewport === this) EditorViews.viewport = ViewportControls.None
    }

    override val camera get() = editorCamera.camera

    override fun screenshot() = viewportRenderer.captureScreenshot()

    override fun toggleGizmo(gizmoId: Int) = gizmoSystem.toggleGizmo(gizmoId)

    override fun frameAll() {
        val scene = sceneManager.currentScene
        if (scene != null && !editorCamera.frameAll(scene)) logger.logEditor("Frame All: nothing visible to frame")
    }

    override fun focusSelected() {
        val selected = sceneManager.currentScene?.selectedGameObject ?: return
        val path = ViewportFraming.pathBounds(selected)
        if (path != null) {
            editorCamera.frame(path)
        } else if (!frameText(selected)) {
            val pos = selected.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: return
            editorCamera.transform.translation.set(Vector3f(pos).add(FOCUS_OFFSET, FOCUS_OFFSET, FOCUS_OFFSET))
            editorCamera.transform.lookAt(pos)
        }
        logger.logEditor("Focused on: ${selected.name}")
    }

    private fun frameText(selected: GameObject): Boolean {
        val label = WorldTextBounds.labelOf(selected) ?: return false
        val bounds = WorldTextBounds.sphere(label)
        val direction = WorldTextBounds.readingDirection(label)
        if (direction == null) editorCamera.frame(bounds) else editorCamera.frame(bounds, direction)
        return true
    }

    override fun resetCamera() {
        editorCamera.transform.translation.set(0f, RESET_HEIGHT, RESET_DISTANCE)
        editorCamera.transform.rotation.set(0f, 0f, 0f)
        logger.logEditor("Reset camera")
    }

    private fun followPlay(playing: Boolean) {
        val events = engine.eventSystem
        if (!playing) {
            events.publish(CameraAction.SetCamera(editorCamera.camera, editorCamera.transform))
            return
        }
        val sceneCameras = sceneManager.currentScene?.getAllComponents<CameraComponent>().orEmpty()
        val sceneCamera = sceneCameras.firstOrNull { it.isDefault } ?: sceneCameras.firstOrNull() ?: return
        events.publish(CameraAction.SetCamera(sceneCamera, sceneCamera.gameObject?.getComponent<Transform>()))
    }

    private companion object {
        const val FOCUS_OFFSET = 5f
        const val RESET_HEIGHT = 5f
        const val RESET_DISTANCE = 20f
    }
}
