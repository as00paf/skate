package com.pafoid.skate.editor.ui.windows.rendergraph

class RenderGraphView {
    var zoom: Float = 1f
        private set
    var panX: Float = 0f
        private set
    var panY: Float = 0f
        private set
    var fitted: Boolean = true

    fun toScreenX(worldX: Float) = panX + worldX * zoom
    fun toScreenY(worldY: Float) = panY + worldY * zoom
    fun toWorldX(screenX: Float) = (screenX - panX) / zoom
    fun toWorldY(screenY: Float) = (screenY - panY) / zoom

    fun panBy(dx: Float, dy: Float) {
        fitted = fitted && dx == 0f && dy == 0f
        panX += dx
        panY += dy
    }

    fun zoomAt(factor: Float, anchorX: Float, anchorY: Float) {
        fitted = false
        val wx = toWorldX(anchorX)
        val wy = toWorldY(anchorY)
        zoom = (zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        panX = anchorX - wx * zoom
        panY = anchorY - wy * zoom
    }

    fun actualSize() {
        fitted = false
        zoom = 1f
        panX = 0f
        panY = 0f
    }

    fun fit(width: Float, height: Float, viewW: Float, viewH: Float) {
        if (width <= 0f || height <= 0f || viewW <= 0f || viewH <= 0f) return
        zoom = fitZoom(width, height, viewW, viewH).coerceIn(MIN_ZOOM, MAX_ZOOM)
        panX = (viewW - width * zoom) / 2f
        panY = (viewH - height * zoom) / 2f
    }

    companion object {
        const val MIN_ZOOM = 0.25f
        const val MAX_ZOOM = 2f

        fun fitZoom(width: Float, height: Float, viewW: Float, viewH: Float): Float =
            minOf(viewW / width, viewH / height, 1f)
    }
}

sealed class GraphHit {
    data class Toggle(val node: Int) : GraphHit()
    data class Expander(val node: Int) : GraphHit()
    data class Stage(val node: Int, val stage: Int) : GraphHit()
    data class Pin(val node: Int, val resource: String, val isInput: Boolean) : GraphHit()
    data class Node(val node: Int) : GraphHit()
}

object GraphHitTest {
    fun at(layout: GraphLayout, x: Float, y: Float, pinRadius: Float = 6f): GraphHit? {
        for (node in layout.nodes) {
            node.toggle?.let { if (it.contains(x, y)) return GraphHit.Toggle(node.index) }
            node.expander?.let { if (it.contains(x, y)) return GraphHit.Expander(node.index) }
            node.stageRows.forEachIndexed { s, r -> if (r.contains(x, y)) return GraphHit.Stage(node.index, s) }
            (node.inputs + node.outputs).forEach { pin ->
                val dx = pin.x - x
                val dy = pin.y - y
                if (dx * dx + dy * dy <= pinRadius * pinRadius) return GraphHit.Pin(node.index, pin.resource, pin.isInput)
            }
            if (node.rect.contains(x, y)) return GraphHit.Node(node.index)
        }
        return null
    }
}
