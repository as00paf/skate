package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.assetimport.blender.ModelDrop
import com.pafoid.skate.editor.data.PrefabData
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.windows.viewport.ViewportRenderer
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.input.InputProvider
import imgui.ImGui
import org.joml.Vector3f
import kotlin.math.abs

class ViewportDragDropHandler(
    private val viewportRenderer: ViewportRenderer,
    private val editorCamera: EditorCamera,
    private val inputProvider: InputProvider
) {
    fun renderDragDropTarget(scene: Scene?) {
        if (scene == null) return

        ImGui.setCursorPos(viewportRenderer.imageScreenPosX, viewportRenderer.imageScreenPosY + 40f)
        if (ImGui.beginDragDropTarget()) {
            val prefabPayload = ImGui.acceptDragDropPayload<PrefabData>(PrefabData.PAYLOAD)

            val payloadTexture = ImGui.acceptDragDropPayload<String>("TEXTURE")
            val payloadSound = ImGui.acceptDragDropPayload<String>("SOUND")
            val payloadAnimation = ImGui.acceptDragDropPayload<Animation>("ANIMATION")
            val payloadFile = ImGui.acceptDragDropPayload<String>("FILE_PATH")

            // A model (or a.blend, through its imported GLB) from the Project window
            payloadFile?.let(ModelDrop::modelFor)?.let { model ->
                EditorViews.objects.dropModel(model, computeDropPosition())
            }

            if (prefabPayload != null) {
                computeDropPosition()?.let { hitPoint ->
                    EditorViews.objects.spawnPrefab(prefabPayload.type, hitPoint, prefabPayload.material)
                }
            }

            if (payloadTexture != null) {
                val hoveredObject = scene.hoveredGameObject
                val dropPosition = computeDropPosition()
                EditorViews.objects.dropTexture(payloadTexture, hoveredObject, dropPosition)
            }

            if (payloadSound != null) {
                val hoveredObject = scene.hoveredGameObject
                if (hoveredObject != null) {
                    EditorViews.objects.dropSound(payloadSound, hoveredObject)
                }
            }

            if (payloadAnimation != null) {
                val hoveredObject = scene.hoveredGameObject
                if (hoveredObject != null) {
                    EditorViews.objects.applyAnimation(payloadAnimation, hoveredObject)
                }
            }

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
