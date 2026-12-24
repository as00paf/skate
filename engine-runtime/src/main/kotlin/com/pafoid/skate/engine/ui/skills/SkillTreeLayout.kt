package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.gameplay.skills.SkillNode
import com.pafoid.skate.engine.ui.UiRectF
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** The line from the skill [from] to the skill [to] that requires it, as straight pieces. */
data class SkillLink(val from: String, val to: String, val pieces: List<UiRectF>)

/** Where a tree's nodes and links go in its area; [scale] is how much they shrank to fit. */
data class SkillTreePlan(val scale: Float, val nodes: Map<String, UiRectF>, val links: List<SkillLink>)

/** Places a tree's nodes by column and row, centred in the area, and shrinks a tree that is too large for it. */
object SkillTreeLayout {
    const val NODE_WIDTH = 260f
    const val NODE_HEIGHT = 96f
    const val GAP_X = 48f
    const val GAP_Y = 56f
    const val LINK_THICKNESS = 6f

    fun plan(nodes: List<SkillNode>, width: Float, height: Float): SkillTreePlan {
        if (nodes.isEmpty()) return SkillTreePlan(1f, emptyMap(), emptyList())
        val left = nodes.minOf { it.column }
        val top = nodes.minOf { it.row }
        val treeWidth = span(nodes.maxOf { it.column } - left, NODE_WIDTH, GAP_X)
        val treeHeight = span(nodes.maxOf { it.row } - top, NODE_HEIGHT, GAP_Y)
        val scale = min(1f, min(width / treeWidth, height / treeHeight))
        val originX = (width - treeWidth * scale) * 0.5f
        val originY = (height - treeHeight * scale) * 0.5f
        val rects = nodes.associate {
            it.id to UiRectF(
                originX + (it.column - left) * (NODE_WIDTH + GAP_X) * scale,
                originY + (it.row - top) * (NODE_HEIGHT + GAP_Y) * scale,
                NODE_WIDTH * scale,
                NODE_HEIGHT * scale,
            )
        }
        val links = nodes.flatMap { node ->
            node.links.map { SkillLink(it, node.id, pieces(rects.getValue(it), rects.getValue(node.id), scale)) }
        }
        return SkillTreePlan(scale, rects, links)
    }

    private fun span(steps: Int, size: Float, gap: Float) = steps * (size + gap) + size

    /** Within a row a straight line; between rows down, across in the gap above the lower node, and down again. */
    private fun pieces(a: UiRectF, b: UiRectF, scale: Float): List<UiRectF> {
        val line = LINK_THICKNESS * scale
        if (a.y == b.y) return listOf(across(a.centerX, b.centerX, a.centerY, line))
        val (upper, lower) = if (a.y < b.y) a to b else b to a
        val turn = lower.y - GAP_Y * 0.5f * scale
        return listOf(
            down(upper.centerX, upper.bottom, turn, line),
            across(upper.centerX, lower.centerX, turn, line),
            down(lower.centerX, turn, lower.y, line),
        )
    }

    private fun across(x0: Float, x1: Float, y: Float, line: Float) =
        UiRectF(min(x0, x1) - line * 0.5f, y - line * 0.5f, abs(x1 - x0) + line, line)

    private fun down(x: Float, y0: Float, y1: Float, line: Float) =
        UiRectF(x - line * 0.5f, y0, line, max(0f, y1 - y0))
}
