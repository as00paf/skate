package com.pafoid.skate.editor.imgui.map

import com.pafoid.skate.editor.assetimport.osm.GeoPoint
import com.pafoid.skate.editor.assetimport.osm.map.TileKey
import com.pafoid.skate.engine.render.rhi.RhiTexture
import imgui.ImDrawList
import imgui.ImGui
import imgui.flag.ImGuiButtonFlags
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiMouseButton
import imgui.flag.ImGuiMouseCursor
import java.util.Locale

/**
 * The embedded slippy map (AST-17 §3.1, EDT-71), generic: one region of the window drawing, in order, the tiles of
 * [MapView] (a neutral grid where a tile is not ready), an optional [MapOverlay], the [AreaSelection] with its handles
 * and size, and the attribution, bottom-right and always visible.
 *
 * Input: left-drag pans, or draws an area while [selecting] is on; dragging the area's handles resizes it, dragging
 * inside moves it; the wheel zooms around the cursor, a double-click zooms in, the arrow keys pan while it is focused.
 */
class MapWidget(
    private val view: MapView,
    private val selection: AreaSelection,
    private val tiles: MapTileTextures<*, RhiTexture>,
) {
    /** Draw mode: a left-drag on empty map draws a new area instead of panning. */
    var selecting = false

    private var dragging = DragKind.NONE

    private enum class DragKind { NONE, PAN, SELECTION }

    /**
     * Draws the map [width] × [height] at the cursor. [attribution] is the tile source's line (clicking it calls
     * [onAttribution]); [offline] shows the cached-tiles notice. Returns true when the selection changed this frame.
     */
    fun render(
        id: String,
        width: Float,
        height: Float,
        attribution: String,
        offline: Boolean,
        offlineText: String,
        overlay: MapOverlay?,
        onAttribution: () -> Unit,
    ): Boolean {
        val ox = ImGui.getCursorScreenPosX()
        val oy = ImGui.getCursorScreenPosY()
        val w = width.toDouble()
        val h = height.toDouble()
        ImGui.invisibleButton(id, width, height, ImGuiButtonFlags.MouseButtonLeft)
        val hovered = ImGui.isItemHovered()
        val active = ImGui.isItemActive()
        val focused = ImGui.isItemFocused()
        val before = selection.box
        val mx = (ImGui.getMousePosX() - ox).toDouble()
        val my = (ImGui.getMousePosY() - oy).toDouble()

        // ---- input
        val io = ImGui.getIO()
        if (hovered && io.mouseWheel != 0f) view.zoomAt(mx, my, w, h, io.mouseWheel * MapView.WHEEL_STEP)
        if (hovered && ImGui.isMouseDoubleClicked(ImGuiMouseButton.Left) && selection.hit(view, w, h, mx, my) == null) view.zoomAt(mx, my, w, h, 1.0)
        if (ImGui.isItemActivated()) {
            dragging = if (selection.begin(view, w, h, mx, my, selecting)) DragKind.SELECTION else DragKind.PAN
        }
        if (active) when (dragging) {
            DragKind.PAN -> if (io.mouseDeltaX != 0f || io.mouseDeltaY != 0f) view.pan(io.mouseDeltaX.toDouble(), io.mouseDeltaY.toDouble())
            DragKind.SELECTION -> selection.drag(view, w, h, mx, my)
            DragKind.NONE -> Unit
        }
        if (!active && dragging != DragKind.NONE) {
            if (dragging == DragKind.SELECTION) selection.end()
            dragging = DragKind.NONE
        }
        if (focused) {
            val step = ARROW_PAN_PX
            if (ImGui.isKeyPressed(ImGuiKey.LeftArrow)) view.pan(step, 0.0)
            if (ImGui.isKeyPressed(ImGuiKey.RightArrow)) view.pan(-step, 0.0)
            if (ImGui.isKeyPressed(ImGuiKey.UpArrow)) view.pan(0.0, step)
            if (ImGui.isKeyPressed(ImGuiKey.DownArrow)) view.pan(0.0, -step)
        }
        if (hovered) cursor(mx, my, w, h)

        // ---- draw
        val draw = ImGui.getWindowDrawList()
        draw.pushClipRect(ox, oy, ox + width, oy + height, true)
        draw.addRectFilled(ox, oy, ox + width, oy + height, BACKGROUND)
        drawTiles(draw, ox, oy, w, h)
        overlay?.let { drawOverlay(draw, it, ox, oy, w, h) }
        drawSelection(draw, ox, oy, w, h)
        if (offline) drawLabel(draw, offlineText, ox + 6f, oy + 6f)
        val clicked = drawAttribution(draw, attribution, ox, oy, width, height, hovered)
        draw.popClipRect()
        if (clicked) onAttribution()
        return selection.box != before
    }

    private fun drawTiles(draw: ImDrawList, ox: Float, oy: Float, w: Double, h: Double) {
        val visible = view.visibleTiles(w, h)
        val ready: Map<TileKey, RhiTexture> = tiles.frame(visible.map { it.key })
        for (t in visible) {
            val x0 = ox + t.left.toFloat()
            val y0 = oy + t.top.toFloat()
            val x1 = x0 + t.size.toFloat()
            val y1 = y0 + t.size.toFloat()
            val texture = ready[t.key]
            if (texture != null) {
                draw.addImage(texture.nativeHandle, x0, y0, x1, y1)
            } else {
                draw.addRectFilled(x0, y0, x1, y1, PLACEHOLDER)
                draw.addRect(x0, y0, x1, y1, GRID)
            }
        }
    }

    private fun drawOverlay(draw: ImDrawList, overlay: MapOverlay, ox: Float, oy: Float, w: Double, h: Double) {
        for (shape in overlay.shapes) {
            if (shape.points.size < 2) continue
            val color = when (shape.kind) {
                OverlayKind.BUILDING -> BUILDING
                OverlayKind.ROAD -> ROAD
                OverlayKind.SURFACE -> SURFACE
                OverlayKind.CHUNK_GRID -> CHUNK
            }
            val thickness = if (shape.kind == OverlayKind.ROAD) 2f else 1f
            var prev: Pair<Double, Double>? = null
            for (p in shape.points) {
                val s = view.screenOf(p, w, h)
                prev?.let { draw.addLine(ox + it.first.toFloat(), oy + it.second.toFloat(), ox + s.first.toFloat(), oy + s.second.toFloat(), color, thickness) }
                prev = s
            }
        }
    }

    private fun drawSelection(draw: ImDrawList, ox: Float, oy: Float, w: Double, h: Double) {
        val b = selection.box ?: return
        val (x0, y0) = view.screenOf(GeoPoint(b.north, b.west), w, h)
        val (x1, y1) = view.screenOf(GeoPoint(b.south, b.east), w, h)
        val ax = ox + x0.toFloat(); val ay = oy + y0.toFloat(); val bx = ox + x1.toFloat(); val by = oy + y1.toFloat()
        draw.addRectFilled(ax, ay, bx, by, SELECTION_FILL)
        draw.addRect(ax, ay, bx, by, SELECTION_LINE, 0f, 0, 2f)
        val s = AreaSelection.HANDLE_PX.toFloat()
        val mxs = (ax + bx) / 2; val mys = (ay + by) / 2
        for ((hx, hy) in listOf(ax to ay, mxs to ay, bx to ay, bx to mys, bx to by, mxs to by, ax to by, ax to mys)) {
            draw.addRectFilled(hx - s / 2, hy - s / 2, hx + s / 2, hy + s / 2, SELECTION_LINE)
        }
        val (wm, hm) = b.sizeMetres
        drawLabel(draw, sizeLabel(wm, hm), ax + 4f, by + 4f)
    }

    private fun drawLabel(draw: ImDrawList, text: String, x: Float, y: Float) {
        val size = ImGui.calcTextSize(text)
        draw.addRectFilled(x - 3f, y - 1f, x + size.x + 3f, y + size.y + 1f, LABEL_BG, 3f)
        draw.addText(x, y, LABEL_TEXT, text)
    }

    /** The attribution, bottom-right; true when clicked. */
    private fun drawAttribution(draw: ImDrawList, text: String, ox: Float, oy: Float, width: Float, height: Float, hovered: Boolean): Boolean {
        val size = ImGui.calcTextSize(text)
        val x = ox + width - size.x - 6f
        val y = oy + height - size.y - 4f
        draw.addRectFilled(x - 4f, y - 2f, ox + width, oy + height, LABEL_BG)
        draw.addText(x, y, LABEL_TEXT, text)
        val over = hovered && ImGui.getMousePosX() >= x - 4f && ImGui.getMousePosY() >= y - 2f
        if (over) ImGui.setMouseCursor(ImGuiMouseCursor.Hand)
        return over && ImGui.isMouseReleased(ImGuiMouseButton.Left) && dragging == DragKind.NONE && ImGui.getMouseDragDeltaX() == 0f
    }

    private fun cursor(mx: Double, my: Double, w: Double, h: Double) {
        val handle = selection.hit(view, w, h, mx, my)
        ImGui.setMouseCursor(
            when (handle) {
                AreaSelection.Handle.N, AreaSelection.Handle.S -> ImGuiMouseCursor.ResizeNS
                AreaSelection.Handle.E, AreaSelection.Handle.W -> ImGuiMouseCursor.ResizeEW
                AreaSelection.Handle.NE, AreaSelection.Handle.SW -> ImGuiMouseCursor.ResizeNESW
                AreaSelection.Handle.NW, AreaSelection.Handle.SE -> ImGuiMouseCursor.ResizeNWSE
                AreaSelection.Handle.INSIDE -> ImGuiMouseCursor.ResizeAll
                null -> if (selecting) ImGuiMouseCursor.Arrow else ImGuiMouseCursor.Hand
            },
        )
    }

    companion object {
        const val ARROW_PAN_PX = 64.0

        /** "640 m × 480 m (0.31 km²)". */
        fun sizeLabel(widthMetres: Double, heightMetres: Double): String =
            String.format(Locale.ROOT, "%d m × %d m (%.2f km²)", widthMetres.toLong(), heightMetres.toLong(), widthMetres * heightMetres / 1e6)

        private fun rgba(r: Int, g: Int, b: Int, a: Int = 255): Int = (a shl 24) or (b shl 16) or (g shl 8) or r

        private val BACKGROUND = rgba(40, 42, 46)
        private val PLACEHOLDER = rgba(52, 55, 60)
        private val GRID = rgba(70, 74, 80)
        private val BUILDING = rgba(120, 120, 120, 230)
        private val ROAD = rgba(40, 40, 40, 230)
        private val SURFACE = rgba(60, 150, 70, 230)
        private val CHUNK = rgba(255, 170, 40, 160)
        private val SELECTION_FILL = rgba(60, 140, 255, 40)
        private val SELECTION_LINE = rgba(60, 140, 255, 255)
        private val LABEL_BG = rgba(20, 20, 20, 190)
        private val LABEL_TEXT = rgba(235, 235, 235)
    }
}
