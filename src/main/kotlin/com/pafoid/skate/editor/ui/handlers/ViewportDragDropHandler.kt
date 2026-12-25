package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.data.PrefabData
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.imgui.EditorToast
import com.pafoid.skate.editor.systems.GizmoSystem
import com.pafoid.skate.editor.ui.windows.assetBrowser.FileListTab
import com.pafoid.skate.editor.ui.windows.viewport.ViewportRenderer
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.input.InputProvider
import imgui.ImGui
import org.joml.Vector3f
import kotlin.math.abs

class ViewportDragDropHandler(
    private val viewportRenderer: ViewportRenderer,
    private val editorCamera: EditorCamera,
    private val inputProvider: InputProvider,
    private val gizmos: GizmoSystem,
    private val strings: StringManager,
) {
    private val drops = ViewportDrops(
        object : ViewportPointer {
            override fun drawnObject(scene: Scene) = gizmos.drawnObjectUnderMouse(scene)
            override fun icon(scene: Scene) = gizmos.selectionGizmo.iconUnderMouse(scene)
            override fun ground() = computeDropPosition()
        },
        onMissed = { EditorToast.show(strings.getString("viewport.drop.missed")) },
    )

    fun renderDragDropTarget(scene: Scene?) {
        if (scene == null) return

        ImGui.setCursorPos(viewportRenderer.imageScreenPosX, viewportRenderer.imageScreenPosY + 40f)
        if (ImGui.beginDragDropTarget()) {
            val prefab = ImGui.acceptDragDropPayload<PrefabData>(PrefabData.PAYLOAD)
            val texture = ImGui.acceptDragDropPayload<String>("TEXTURE")
            val sound = ImGui.acceptDragDropPayload<String>("SOUND")
            val animation = ImGui.acceptDragDropPayload<Animation>("ANIMATION")
            val file = ImGui.acceptDragDropPayload<String>("FILE_PATH")
                ?: ImGui.acceptDragDropPayload<String>(FileListTab.PAYLOAD)

            file?.let(drops::file)
            prefab?.let(drops::prefab)
            texture?.let { drops.texture(scene, it) }
            sound?.let { drops.sound(scene, it) }
            animation?.let { drops.animation(scene, it) }

            ImGui.endDragDropTarget()
        }
    }

    private fun computeDropPosition(): Vector3f? {
        val ray = inputProvider.screenToRay(editorCamera.camera)

        if (abs(ray.direction.y) > 0.0001f) {
            val t = -ray.origin.y / ray.direction.y
            if (t > 0) {
                return Vector3f(ray.direction).mul(t).add(ray.origin)
            }
        }
        return null
    }
}
