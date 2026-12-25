package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIMapComponent
import com.pafoid.skate.engine.ui.UIMapMarkerComponent
import com.pafoid.skate.engine.ui.UiRequirements
import com.pafoid.skate.engine.ui.UiTree

object UiViewportPick {

    fun canvases(scene: Scene): List<GameObject> {
        val out = ArrayList<GameObject>()
        fun walk(node: GameObject) {
            for (child in node.persistentChildren) {
                if (!child.isEnabled || child.isDead) continue
                if (child.getComponent<UICanvasComponent>() != null) out.add(child)
                walk(child)
            }
        }
        walk(scene)
        return out
    }

    fun topFirst(canvases: List<GameObject>): List<GameObject> =
        canvases.sortedBy { it.getComponent<UICanvasComponent>()?.sortOrder ?: 0 }.asReversed()

    fun pick(canvases: List<GameObject>, x: Float, y: Float, dpiScale: Float): GameObject? {
        for (canvasGo in topFirst(canvases)) {
            val canvas = canvasGo.getComponent<UICanvasComponent>() ?: continue
            if (!canvas.shown || canvas.scale <= 0f) continue
            val k = canvas.scale / dpiScale
            val cx = x / k
            val cy = y / k
            UiTree.elements(canvasGo).lastOrNull { n ->
                catchesClicks(n.go) && n.covers(cx, cy) && !PickResolver.isLocked(n.go)
            }?.let { return it.go }
        }
        return null
    }

    fun catchesClicks(go: GameObject) = UiRequirements.hasWidget(go) ||
        go.getComponent<UIMapComponent>() != null || go.getComponent<UIMapMarkerComponent>() != null

    fun picksOnClick(selectToolActive: Boolean, uiSelected: Boolean) = selectToolActive || uiSelected
}
