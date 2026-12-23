package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.render.renderer.passes.SelectionOutline
import com.pafoid.skate.engine.render.text.WorldTextLabel
import org.joml.Vector3fc

class WorldTextGizmo(
    private val debugRenderer: DebugRenderer,
    private val drawnTexts: () -> List<WorldTextLabel>,
) {
    fun draw(scene: Scene, eye: Vector3fc) {
        val selected = scene.selectedGameObjects
        if (selected.isEmpty()) return
        drawnTexts().filter { it.entity in selected }.forEach { label ->
            val corners = WorldTextBounds.corners(label, eye)
            corners.forEachIndexed { i, corner ->
                debugRenderer.addLine3D(corner, corners[(i + 1) % corners.size], SelectionOutline.color)
            }
        }
    }
}
