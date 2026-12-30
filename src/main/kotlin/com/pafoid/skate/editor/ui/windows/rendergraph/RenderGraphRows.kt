package com.pafoid.skate.editor.ui.windows.rendergraph

import com.pafoid.skate.engine.render.graph.PassInfo
import com.pafoid.skate.engine.render.graph.RenderGraphInfo

internal class RenderGraphRows(
    private val info: RenderGraphInfo,
    private val sizes: List<Pair<Float, Float>>,
    private val style: GraphLayoutStyle,
    private val node: (index: Int, rect: GraphRect) -> GraphNode,
) {
    private val passes = info.passes
    private val links = links(passes)
    private val gutter = style.columnGap / 2

    fun count(perRow: Int) = (passes.size + perRow - 1) / perRow

    fun layout(perRow: Int): GraphLayout {
        val rows = count(perRow)
        val jumps = links.map { it.takeIf { l -> l.to / perRow - l.from / perRow > 1 } }
        val sideLanes = assignLanes(links.mapIndexed { k, link ->
            jumps[k]?.let { Span(link.net, (link.from / perRow).toFloat(), (link.to / perRow).toFloat()) }
        })
        val left = style.margin + if (rows == 1) 0f else ((sideLanes.maxOrNull() ?: 0) + 1) * style.laneGap + gutter

        val xs = FloatArray(passes.size)
        for (i in passes.indices) {
            xs[i] = if (i % perRow == 0) left else xs[i - 1] + sizes[i - 1].first + style.columnGap
        }
        val routes = links.mapIndexed { k, link ->
            val exit = xs[link.from] + sizes[link.from].first +
                stub(passes[link.from].writes.indexOf(link.resource), passes[link.from].writes.size)
            val entry = xs[link.to] - stub(link.inputIndex, passes[link.to].reads.size)
            val side = left - gutter - sideLanes[k] * style.laneGap
            Route(link, exit, entry, side.takeIf { jumps[k] != null }, link.from / perRow, link.to / perRow)
        }
        val leaving = Array(links.size) { 0 }
        val entering = Array(links.size) { 0 }
        val bandLanes = (0 until rows).map { row ->
            val spans = routes.map { it.leavingSpan(row) } + routes.map { it.enteringSpan(row) }
            val lanes = assignLanes(spans)
            routes.indices.forEach { k ->
                if (spans[k] != null) leaving[k] = lanes[k]
                if (spans[links.size + k] != null) entering[k] = lanes[links.size + k]
            }
            lanes.maxOrNull() ?: 0
        }

        val tops = FloatArray(rows)
        var bottom = style.margin
        for (row in 0 until rows) {
            val band = if (bandLanes[row] > 0) (bandLanes[row] + 1) * style.laneGap else 0f
            tops[row] = bottom + band + if (row > 0) style.laneGap else 0f
            bottom = tops[row] + sizes.drop(row * perRow).take(perRow).maxOf { it.second }
        }
        val nodes = passes.indices.map { i ->
            val rect = GraphRect(xs[i], tops[i / perRow], sizes[i].first, sizes[i].second)
            node(i, rect)
        }
        val edges = routes.mapIndexed { k, route ->
            edge(route, nodes, entering[k], tops[route.toRow] - entering[k] * style.laneGap) {
                tops[route.fromRow + 1] - leaving[k] * style.laneGap
            }
        }
        val right = if (rows == 1) style.margin else gutter + style.margin
        return GraphLayout(
            info.version, rows, nodes, edges,
            width = nodes.maxOf { it.rect.right } + right,
            height = bottom + style.margin,
        )
    }

    private fun stub(pin: Int, pins: Int) = gutter * (pin + 1) / (pins + 1)

    private fun edge(route: Route, nodes: List<GraphNode>, lane: Int, enterY: Float, leaveY: () -> Float): GraphEdge {
        val link = route.link
        val from = nodes[link.from].outputs.first { it.resource == link.resource }
        val to = nodes[link.to].inputs[link.inputIndex]
        val points = buildList {
            add(from.x to from.y)
            if (!route.direct) {
                add(route.exitX to from.y)
                if (route.sideX != null) {
                    val y = leaveY()
                    add(route.exitX to y)
                    add(route.sideX to y)
                    add(route.sideX to enterY)
                } else {
                    add(route.exitX to enterY)
                }
                add(route.entryX to enterY)
                add(route.entryX to to.y)
            }
            add(to.x to to.y)
        }
        return GraphEdge(link.from, link.to, link.resource, lane, points)
    }
}

private class Route(
    val link: Link,
    val exitX: Float,
    val entryX: Float,
    val sideX: Float?,
    val fromRow: Int,
    val toRow: Int,
) {
    val direct get() = fromRow == toRow && link.to == link.from + 1

    fun leavingSpan(row: Int): Span? =
        if (sideX != null && row == fromRow + 1) Span(link.net, sideX, exitX) else null

    fun enteringSpan(row: Int): Span? = when {
        direct || row != toRow -> null
        else -> (sideX ?: exitX).let { Span(link.net, minOf(it, entryX), maxOf(it, entryX)) }
    }
}

internal data class Link(val from: Int, val to: Int, val resource: String, val inputIndex: Int) {
    val net: Any get() = from to resource
}

internal data class Span(val net: Any, val start: Float, val end: Float) {
    fun conflicts(o: Span) = net != o.net && start <= o.end && o.start <= end
}

internal fun links(passes: List<PassInfo>): List<Link> = passes.flatMapIndexed { to, pass ->
    pass.reads.mapIndexedNotNull { k, resource ->
        val from = (to - 1 downTo 0).firstOrNull { resource in passes[it].writes } ?: return@mapIndexedNotNull null
        Link(from, to, resource, k)
    }
}

internal fun assignLanes(spans: List<Span?>): List<Int> {
    val lanes = IntArray(spans.size)
    val used = ArrayList<MutableList<Span>>()
    spans.withIndex().mapNotNull { (k, span) -> span?.let { k to it } }
        .sortedWith(compareBy({ (_, span) -> span.end - span.start }, { (_, span) -> span.start }))
        .forEach { (k, span) ->
            val free = used.indexOfFirst { lane -> lane.none(span::conflicts) }
            val lane = if (free >= 0) free else used.size.also { used += mutableListOf<Span>() }
            used[lane] += span
            lanes[k] = lane + 1
        }
    return lanes.toList()
}
