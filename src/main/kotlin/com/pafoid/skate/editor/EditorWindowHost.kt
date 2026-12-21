package com.pafoid.skate.editor

import com.pafoid.skate.editor.data.PrimitiveType
import com.pafoid.skate.editor.events.PlayModeAction
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.UndoRedoAction
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.operations.EditorUiHost
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.ui.handlers.PlayModeHandler
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.render.data.LightType
import org.joml.Vector3f

/** The editor operations' view of the running window: its Play and the events its menus send. */
class EditorWindowHost(
    private val events: EventSystem,
    private val scenes: SceneManager,
    private val playMode: PlayModeHandler,
) : EditorUiHost {
    override fun play(frames: Int, dt: Float) {
        if (!playMode.playFrames(frames, dt)) {
            throw OpFailure("Play cannot start (no scene, a prefab stage, or Play already runs)")
        }
    }

    override fun menu(path: String) {
        val click = items[path] ?: throw OpFailure("No menu item '$path' (items: ${items.keys.joinToString()})")
        click()
    }

    private fun selected() = scenes.currentScene?.selectedGameObject
    private fun scene() = scenes.currentScene ?: throw OpFailure("No scene is open")

    private fun primitive(name: String, type: PrimitiveType, halfExtents: Vector3f) =
        { events.publish(ViewportAction.CreatePrimitive(name, type, halfExtents)) }

    private fun light(name: String, type: LightType) = { events.publish(ViewportAction.CreateLight(name, type)) }

    private fun onSelection(action: (GameObject) -> Unit) = {
        action(selected() ?: throw OpFailure("Nothing is selected"))
    }

    private val items: Map<String, () -> Unit> = mapOf(
        "play/play_pause" to { events.publish(PlayModeAction.Play) },
        "play/stop" to { events.publish(PlayModeAction.Stop) },
        "play/reset" to { events.publish(PlayModeAction.Reset) },
        "edit/undo" to { events.publish(UndoRedoAction.Undo) },
        "edit/redo" to { events.publish(UndoRedoAction.Redo) },
        "edit/copy" to onSelection { events.publish(ViewportAction.CopyClipboard(it)) },
        "edit/paste" to { events.publish(ViewportAction.PasteClipboard()) },
        "edit/duplicate" to onSelection { events.publish(ViewportAction.Duplicate(it)) },
        "edit/delete" to onSelection { events.publish(ViewportAction.Delete(it, scene())) },
        "file/save_scene" to { events.publish(SceneAction.SaveRequested(scene())) },
        "file/save_project" to { events.publish(ProjectEvent.SaveRequested) },
        "file/new_scene" to { events.publish(SceneAction.CreateRequested) },
        "create/empty" to { events.publish(ViewportAction.CreateEmpty(scene())) },
        "create/cube" to primitive("Cube", PrimitiveType.CUBE, Vector3f(0.5f, 0.5f, 0.5f)),
        "create/sphere" to primitive("Sphere", PrimitiveType.SPHERE, Vector3f(0.5f, 0.5f, 0.5f)),
        "create/cylinder" to primitive("Cylinder", PrimitiveType.CYLINDER, Vector3f(0.5f, 1f, 0.5f)),
        "create/plane" to primitive("Plane", PrimitiveType.PLANE, Vector3f(5f, 0f, 5f)),
        "create/camera" to { events.publish(ViewportAction.CreateCamera(scene())) },
        "create/directional_light" to light("DirectionalLight", LightType.DIRECTIONAL),
        "create/point_light" to light("PointLight", LightType.POINT),
        "create/spot_light" to light("SpotLight", LightType.SPOT),
    )
}
