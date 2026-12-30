package com.pafoid.skate.editor.ui.windows.project.skills

import kotlin.math.floor
import kotlin.math.max

class SkillGridMetrics(em: Float, widestName: Float = 0f) {
    val nodeWidth = max(em * NODE_WIDTH_EMS, widestName + em)
    val nodeHeight = em * NODE_HEIGHT_EMS
    private val gap = em * GAP_EMS
    private val stepX = nodeWidth + gap
    private val stepY = nodeHeight + gap

    fun x(column: Int): Float = gap / 2 + column * stepX

    fun y(row: Int): Float = gap / 2 + row * stepY

    fun cellAt(x: Float, y: Float) =
        SkillCell(max(0, floor(x / stepX).toInt()), max(0, floor(y / stepY).toInt()))

    fun cellOfNode(left: Float, top: Float) = cellAt(left + nodeWidth / 2, top + nodeHeight / 2)

    fun columns(used: Int, width: Float): Int = max(used + 1, (width / stepX).toInt())

    fun rows(used: Int, height: Float): Int = max(used + 1, (height / stepY).toInt())

    fun width(columns: Int): Float = columns * stepX

    fun height(rows: Int): Float = rows * stepY

    private companion object {
        const val NODE_WIDTH_EMS = 11f
        const val NODE_HEIGHT_EMS = 3.2f
        const val GAP_EMS = 1.8f
    }
}
