package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.SceneOps
import com.pafoid.skate.editor.systems.sceneOf
import com.pafoid.skate.editor.terrain.TrailOverlay
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.render.shader.ShaderFeature
import com.pafoid.skate.engine.terrain.surface.MeshTrails
import com.pafoid.skate.engine.terrain.surface.TrailObstacle
import imgui.ImGui

private const val BYTES_PER_MIB = 1024f * 1024f

internal fun RenderComponent.meshTrailRows(engine: Engine) {
    val strings = engine.stringManager
    val owner = gameObject ?: return
    MeshTrails.obstacle(owner) { engine.assetsManager.showsTrails(it) }?.let {
        val key = obstacleKey(it)
        line(key, strings.getString(key))
    }
    val scene = sceneOf(owner) ?: return
    val show = "component.RenderComponent.showTrails"
    if (MImGui.checkbox(strings.getString(show), TrailOverlay.enabled, show)) {
        TrailOverlay.enabled = !TrailOverlay.enabled
    }
    Tooltips.show(strings, "component.RenderComponent.showTrails.tooltip")
    val trails = scene.meshTrails.store
    val mib = trails.bytes / BYTES_PER_MIB
    val count = "component.RenderComponent.trails.count"
    line(count, strings.getString(count, trails.tileCount, mib))
    Tooltips.show(strings, "component.RenderComponent.trails.count.tooltip")
    ImGui.beginDisabled(trails.tileCount == 0)
    val clear = "component.RenderComponent.clearTrails"
    if (strings.tipped(MImGui.fitButton(strings.label(clear)), clear)) {
        EditorViews.run(SceneOps.clearMeshTrails, SceneOps.ClearMeshTrails(scene = scene))
    }
    ImGui.endDisabled()
}

private fun line(key: String, text: String) {
    MImGui.wrappedText(text)
    UiProbe.item(key, text)
}

private fun obstacleKey(obstacle: TrailObstacle): String = when (obstacle) {
    TrailObstacle.COLLIDER -> "component.RenderComponent.trails.none.collider"
    TrailObstacle.SURFACE -> "component.RenderComponent.trails.none.surface"
    TrailObstacle.MOVES -> "component.RenderComponent.trails.none.moves"
    TrailObstacle.SEE_THROUGH -> "component.RenderComponent.trails.none.seeThrough"
    TrailObstacle.SHADER -> "component.RenderComponent.trails.none.shader"
}

private fun AssetsManager.showsTrails(shader: String): Boolean =
    materialShader(shader) == null || materialShaderVariant(shader, ShaderFeature.TRAILS) != null
