package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.animation.clipeditor.AnimationEditorController
import com.pafoid.skate.editor.animation.clipeditor.SkeletonPreview
import com.pafoid.skate.editor.animation.clipeditor.SkinnedPosePreview
import com.pafoid.skate.editor.animation.mocap.TargetRig
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.getComponent
import imgui.ImGui
import imgui.flag.ImGuiMouseButton
import kotlin.math.abs
import org.joml.Vector3f
import com.pafoid.skate.editor.animation.clipeditor.RootPathPreview
import com.pafoid.skate.engine.animation.WarpPoint
import kotlin.math.cos
import kotlin.math.sin

/** The Animation editor's pose preview: the skinned character with its skeleton, orbit and zoom, click a joint to select. */
class AnimationPosePreview(
    private val engine: Engine,
    private val controller: AnimationEditorController,
    private val strings: StringManager,
) {
    private val preview = SkeletonPreview()
    /** The pose on the character's skinned mesh, rendered offscreen under the bone overlay (REN-33). */
    private val skinned = SkinnedPosePreview(
        renderer = { runCatching { engine.renderer.renderResources.renderers.skinnedPreview }.getOrNull() },
        modelFor = ::previewModel,
    )
    private var framedFor: Any? = null
    private var pressAt: FloatArray? = null

    fun render() {
        val (rig, locals) = controller.pose() ?: run {
            MImGui.textDisabled(strings.getString("lbl.animation_editor.no_rig"))
            return
        }
        val w = ImGui.getContentRegionAvailX()
        val h = ImGui.getContentRegionAvailY()
        val ox = ImGui.getCursorScreenPosX()
        val oy = ImGui.getCursorScreenPosY()
        ImGui.invisibleButton("##anim_view", w.coerceAtLeast(1f), h.coerceAtLeast(1f))
        val hovered = ImGui.isItemHovered()
        val pressed = ImGui.isItemActivated()
        val released = ImGui.isItemDeactivated()
        val joints = preview.joints(rig, locals)
        if (framedFor !== rig) { preview.frame(joints); framedFor = rig }
        if (ImGui.isItemActive() && ImGui.isMouseDragging(ImGuiMouseButton.Left, 2f)) {
            preview.orbit(-ImGui.getIO().mouseDeltaX * 0.4f, ImGui.getIO().mouseDeltaY * 0.4f)
        }
        if (hovered && ImGui.getIO().mouseWheel != 0f) preview.zoom(if (ImGui.getIO().mouseWheel > 0f) 0.9f else 1.1f)

        val draw = ImGui.getWindowDrawList()
        draw.addRectFilled(ox, oy, ox + w, oy + h, ImGui.getColorU32(0.1f, 0.1f, 0.12f, 1f))
        // The character in the pose (REN-33); the grid and joints are drawn on top of it
        val character = skinned.draw(rig, locals, preview, w.toInt(), h.toInt())
        if (character != 0) draw.addImage(character.toLong(), ox, oy, ox + w, oy + h, 0f, 1f, 1f, 0f)
        // Ground grid (1 m cells around the origin).
        val gridColor = ImGui.getColorU32(0.3f, 0.3f, 0.35f, 1f)
        val lines = (-5..5).flatMap { i -> listOf(Vector3f(i.toFloat(), 0f, -5f) to Vector3f(i.toFloat(), 0f, 5f), Vector3f(-5f, 0f, i.toFloat()) to Vector3f(5f, 0f, i.toFloat())) }
        val gridScreen = preview.project(lines.flatMap { listOf(it.first, it.second) }.toTypedArray(), w, h)
        for (i in lines.indices) {
            val a = gridScreen[i * 2] ?: continue
            val b = gridScreen[i * 2 + 1] ?: continue
            draw.addLine(ox + a[0], oy + a[1], ox + b[0], oy + b[1], gridColor)
        }
        controller.warpPath()?.let { drawWarpPath(it, ox, oy, w, h) }
        val screen = preview.project(joints, w, h)
        for (i in 0 until rig.boneCount) {
            val p = rig.parents[i]
            val a = screen[i] ?: continue
            if (p >= 0) screen[p]?.let { b -> draw.addLine(ox + a[0], oy + a[1], ox + b[0], oy + b[1], ImGui.getColorU32(0.85f, 0.85f, 0.9f, 1f), 2f) }
        }
        val mx = ImGui.getMousePosX() - ox
        val my = ImGui.getMousePosY() - oy
        val hit = if (hovered) preview.pick(screen, mx, my) else -1
        for (i in 0 until rig.boneCount) {
            val a = screen[i] ?: continue
            val selected = rig.names[i] in controller.selectedBones
            val c = when {
                selected -> ImGui.getColorU32(0.3f, 0.8f, 1f, 1f)
                i == hit -> ImGui.getColorU32(1f, 1f, 0.5f, 1f)
                else -> ImGui.getColorU32(0.95f, 0.6f, 0.2f, 1f)
            }
            draw.addCircleFilled(ox + a[0], oy + a[1], if (selected || i == hit) 5f else 3f, c)
        }
        if (pressed) pressAt = floatArrayOf(mx, my)
        if (hit >= 0) Tooltips.always(rig.names[hit])
        // A click (not an orbit drag) on a joint selects that bone and its keys.
        val press = pressAt
        if (released && press != null) {
            pressAt = null
            val joint = preview.pick(screen, press[0], press[1])
            if (joint >= 0 && abs(mx - press[0]) < 3f && abs(my - press[1]) < 3f) controller.selectBone(rig.names[joint], additive = ImGui.getIO().keyCtrl)
        }
        ImGui.setCursorScreenPos(ox + 6f, oy + 6f)
        if (strings.tippedWith(ImGui.button(Icons.EXPAND), "btn.animation_editor.frame_view")) framedFor = null
    }

    /**
     * The selected warp window's root path (ANI-47): the authored path in grey, the path warped to the preview target
     * in blue (thicker inside the window), and the target as a ghost ring with its facing.
     */
    private fun drawWarpPath(path: RootPathPreview, ox: Float, oy: Float, w: Float, h: Float) {
        val draw = ImGui.getWindowDrawList()
        val window = controller.selectedWarpWindow()
        fun polyline(points: List<WarpPoint>, color: Int, thickness: (WarpPoint) -> Float) {
            val screen = preview.project(points.map { it.position }.toTypedArray(), w, h)
            for (i in 1 until points.size) {
                val a = screen[i - 1] ?: continue
                val b = screen[i] ?: continue
                draw.addLine(ox + a[0], oy + a[1], ox + b[0], oy + b[1], color, thickness(points[i]))
            }
        }
        val inWindow = { p: WarpPoint -> window != null && p.time > window.start && p.time <= window.end }
        polyline(path.authored, ImGui.getColorU32(0.6f, 0.6f, 0.6f, 0.8f)) { 1f }
        polyline(path.warped, ImGui.getColorU32(0.3f, 0.8f, 1f, 1f)) { if (inWindow(it)) 3f else 1.5f }
        val target = path.target ?: return
        val facing = Vector3f(sin(target.yaw), 0f, cos(target.yaw)).mul(0.3f).add(target.position)
        val ends = preview.project(arrayOf(target.position, facing), w, h)
        val a = ends[0] ?: return
        val ghost = ImGui.getColorU32(0.3f, 0.8f, 1f, 0.55f)
        draw.addCircle(ox + a[0], oy + a[1], 9f, ghost, 20, 2f)
        ends[1]?.let { b -> draw.addLine(ox + a[0], oy + a[1], ox + b[0], oy + b[1], ghost, 2f) }
        val near = abs(ImGui.getMousePosX() - ox - a[0]) <= 9f && abs(ImGui.getMousePosY() - oy - a[1]) <= 9f
        if (near && window != null) Tooltips.always(strings.getString("lbl.animation_editor.warp.ghost", window.name))
    }

    /** The skinned mesh of the preview rig: the skater's model, or the selected object's (REN-33). */
    private fun previewModel(): `3dModel`? = when (controller.rig) {
        TargetRig.SKATER -> engine.assetsManager.getModel(Assets.Models.JAMES)
        TargetRig.SELECTED -> engine.sceneManager.currentScene?.selectedGameObject?.getComponent<RenderComponent>()?.model
    }
}
