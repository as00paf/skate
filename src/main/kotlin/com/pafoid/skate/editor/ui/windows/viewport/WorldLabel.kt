package com.pafoid.skate.editor.ui.windows.viewport

import com.pafoid.skate.engine.ecs.components.CameraComponent
import imgui.ImGui
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f

object WorldLabel {
    fun project(world: Vector3f, camera: CameraComponent, image: FloatArray): Vector2f? {
        val x = image[0]
        val y = image[1]
        val w = image[2]
        val h = image[3]
        val clip = Vector4f(world, 1f).mul(camera.view).mul(camera.projection)
        val ndcX = clip.x / clip.w
        val ndcY = clip.y / clip.w
        val shown = w > 0f && h > 0f && clip.w > 1e-5f && ndcX in -1f..1f && ndcY in -1f..1f
        return if (shown) Vector2f(x + (ndcX + 1f) * 0.5f * w, y + (1f - ndcY) * 0.5f * h) else null
    }

    fun draw(text: String, world: Vector3f, camera: CameraComponent, image: FloatArray, rgb: Vector3f) {
        val at = project(world, camera, image) ?: return
        val size = ImGui.calcTextSize(text)
        val x = at.x - size.x / 2f
        val y = at.y - size.y / 2f
        val draw = ImGui.getWindowDrawList()
        val backing = ImGui.getColorU32(0f, 0f, 0f, BACKING_ALPHA)
        draw.addRectFilled(x - PAD, y - PAD, x + size.x + PAD, y + size.y + PAD, backing, PAD)
        draw.addText(x, y, ImGui.getColorU32(rgb.x, rgb.y, rgb.z, 1f), text)
    }

    private const val PAD = 3f
    private const val BACKING_ALPHA = 0.6f
}
