package com.pafoid.skate.editor.ui.windows.rendergraph

import com.pafoid.skate.engine.render.graph.PassInfo
import com.pafoid.skate.engine.render.graph.RenderGraphInfo
import com.pafoid.skate.engine.render.graph.RenderResourceIds

internal val PassInfo.runs: Boolean get() = enabled && !skipped

data class GraphRect(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right: Float get() = x + w
    val bottom: Float get() = y + h
    fun contains(px: Float, py: Float): Boolean = px >= x && px <= right && py >= y && py <= bottom
    fun overlaps(o: GraphRect): Boolean = x < o.right && o.x < right && y < o.bottom && o.y < bottom
}

data class GraphLayoutStyle(
    val lineHeight: Float = 18f,
    val padding: Float = 8f,
    val columnGap: Float = 56f,
    val laneGap: Float = 12f,
    val margin: Float = 16f,
    val toggleSize: Float = 16f,
    val minNodeWidth: Float = 150f,
)

data class GraphPin(val resource: String, val isInput: Boolean, val x: Float, val y: Float, val labelX: Float, val labelY: Float, val hasWriter: Boolean)

data class GraphNode(
    val index: Int,
    val pass: PassInfo,
    val rect: GraphRect,
    val header: GraphRect,
    val toggle: GraphRect?,
    val expander: GraphRect?,
    val timingRow: GraphRect,
    val barRow: GraphRect,
    val inputs: List<GraphPin>,
    val outputs: List<GraphPin>,
    val stageRows: List<GraphRect>,
)

data class GraphEdge(
    val fromNode: Int,
    val toNode: Int,
    val resource: String,
    val lane: Int,
    val points: List<Pair<Float, Float>>,
)

data class GraphLayout(
    val version: Int,
    val rows: Int,
    val nodes: List<GraphNode>,
    val edges: List<GraphEdge>,
    val width: Float,
    val height: Float,
)

object RenderGraphLayout {

    const val TIMING_TEMPLATE = "GPU 00.00 ms  CPU 00.00 ms"

    fun candidates(
        info: RenderGraphInfo,
        measure: (String) -> Float,
        label: (String) -> String,
        expanded: Set<String> = emptySet(),
        style: GraphLayoutStyle = GraphLayoutStyle(),
    ): List<GraphLayout> {
        val passes = info.passes
        val sizes = passes.map { nodeSize(it, it.id in expanded, measure, label, style) }
        val rows = RenderGraphRows(info, sizes, style) { i, rect -> node(i, rect, expanded, passes, style) }
        return (1..passes.size).groupBy(rows::count).toSortedMap()
            .map { (_, sameRows) -> rows.layout(sameRows.first()) }
    }

    fun best(layouts: List<GraphLayout>, viewW: Float, viewH: Float): GraphLayout =
        layouts.maxBy { RenderGraphView.fitZoom(it.width, it.height, viewW, viewH) }

    private fun pinRows(pass: PassInfo) = maxOf(pass.reads.size, pass.writes.size)

    private fun stageRows(pass: PassInfo, expanded: Boolean) = if (expanded) pass.stages.size else 0

    private fun nodeSize(pass: PassInfo, expanded: Boolean, measure: (String) -> Float, label: (String) -> String, style: GraphLayoutStyle): Pair<Float, Float> {
        val headerW = style.toggleSize * 2 + measure(label(pass.labelKey)) + style.padding * 2
        val timingW = measure(TIMING_TEMPLATE)
        val pinW = (0 until pinRows(pass)).maxOfOrNull { r ->
            val inW = pass.reads.getOrNull(r)?.let { measure(label(resourceKey(it))) } ?: 0f
            val outW = pass.writes.getOrNull(r)?.let { measure(label(resourceKey(it))) } ?: 0f
            inW + outW + style.padding * 3
        } ?: 0f
        val stageW = if (expanded) pass.stages.maxOfOrNull { style.toggleSize + measure(label(it.labelKey)) + style.padding } ?: 0f else 0f
        val width = maxOf(style.minNodeWidth, headerW, timingW + style.padding * 2, pinW, stageW + style.padding * 2)
        val rows = 3 + pinRows(pass) + stageRows(pass, expanded)
        return width to rows * style.lineHeight + style.padding * 2
    }

    private fun node(
        index: Int,
        rect: GraphRect,
        expandedIds: Set<String>,
        passes: List<PassInfo>,
        style: GraphLayoutStyle,
    ): GraphNode {
        val pass = passes[index]
        val expanded = pass.id in expandedIds
        val lh = style.lineHeight
        fun row(r: Int) = GraphRect(rect.x + style.padding, rect.y + style.padding + r * lh, rect.w - style.padding * 2, lh)
        val header = row(0)
        val ts = style.toggleSize
        val toggle = if (pass.required) null else GraphRect(header.right - ts, header.y + (lh - ts) / 2, ts, ts)
        val expander = if (pass.stages.isEmpty()) null else GraphRect(header.x, header.y + (lh - ts) / 2, ts, ts)
        val writtenBefore = { resource: String -> (0 until index).any { resource in passes[it].writes } }

        val inputs = pass.reads.mapIndexed { k, resource ->
            val r = row(3 + k)
            GraphPin(resource, true, rect.x, r.y + lh / 2, r.x, r.y, writtenBefore(resource))
        }
        val outputs = pass.writes.mapIndexed { k, resource ->
            val r = row(3 + k)
            GraphPin(resource, false, rect.right, r.y + lh / 2, r.right, r.y, true)
        }
        val firstStage = 3 + pinRows(pass)
        val stages = (0 until stageRows(pass, expanded)).map { row(firstStage + it) }
        return GraphNode(index, pass, rect, header, toggle, expander, row(1), row(2), inputs, outputs, stages)
    }

    fun resourceKey(resource: String): String = RenderResourceIds.labelKey(resource)
}

class RenderGraphLayoutCache(private val compute: () -> List<GraphLayout>) {
    private var key: List<Any>? = null
    private var layouts: List<GraphLayout> = emptyList()
    private var rows = 0

    var computeCount = 0
        private set

    var keepRows = false

    fun get(version: Int, expanded: Set<String>, fontSize: Float, viewW: Float, viewH: Float): GraphLayout {
        val k = listOf(version, expanded.toSet(), fontSize)
        if (k != key) {
            key = k
            computeCount++
            layouts = compute()
        }
        val kept = if (keepRows) layouts.firstOrNull { it.rows == rows } else null
        return (kept ?: RenderGraphLayout.best(layouts, viewW, viewH)).also { rows = it.rows }
    }
}
