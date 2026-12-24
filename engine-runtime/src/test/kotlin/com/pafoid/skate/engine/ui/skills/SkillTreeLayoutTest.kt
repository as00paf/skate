package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.gameplay.skills.SkillNode
import com.pafoid.skate.engine.gameplay.skills.SkillNodeState
import com.pafoid.skate.engine.ui.UiRectF
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val W = 1520f
private const val H = 520f

class SkillTreeLayoutTest {
    private fun node(id: String, column: Int, row: Int, vararg links: String) = SkillNode(
        id, id, id, "", column, row, SkillNodeState.AVAILABLE, 0, 1, 1, false, null, false, links.toList(),
    )

    private fun SkillTreePlan.rect(id: String) = nodes.getValue(id)

    @Test
    fun Plan_CentresATreeWhateverItsFirstCell() {
        val plan = SkillTreeLayout.plan(listOf(node("a", 3, 5), node("b", 4, 5)), W, H)
        assertEquals(1f, plan.scale)
        assertEquals(W, plan.rect("a").x + plan.rect("b").right, 0.01f)
        assertEquals(H / 2, plan.rect("a").centerY, 0.01f)
        assertEquals(SkillTreeLayout.GAP_X, plan.rect("b").x - plan.rect("a").right, 0.01f)
    }

    @Test
    fun Plan_ShrinksALargeTreeIntoTheArea() {
        val nodes = (0..9).flatMap { c -> (0..7).map { r -> node("$c-$r", c, r) } }
        val plan = SkillTreeLayout.plan(nodes, W, H)
        assertTrue(plan.scale < 1f)
        plan.nodes.values.forEach {
            assertTrue(it.x >= -0.01f && it.right <= W + 0.01f && it.y >= -0.01f && it.bottom <= H + 0.01f, "$it")
        }
        assertEquals(SkillTreeLayout.NODE_WIDTH * plan.scale, plan.rect("0-0").w, 0.01f)
    }

    @Test
    fun Links_JoinTheirSkillsAndTurnInTheGapAboveTheLowerOne() {
        val plan = SkillTreeLayout.plan(listOf(node("a", 0, 0), node("b", 1, 2, "a"), node("c", 0, 1)), W, H)
        val link = plan.links.single()
        assertEquals("a" to "b", link.from to link.to)
        val (first, across, last) = link.pieces
        assertEquals(plan.rect("a").bottom, first.y, 0.01f)
        assertEquals(plan.rect("a").centerX, first.centerX, 0.01f)
        assertTrue(across.y > plan.rect("c").bottom && across.bottom < plan.rect("b").y)
        assertEquals(plan.rect("b").centerX, last.centerX, 0.01f)
        assertEquals(plan.rect("b").y, last.bottom, 0.01f)
    }

    @Test
    fun Links_WithinARowAreOneStraightLine() {
        val plan = SkillTreeLayout.plan(listOf(node("a", 0, 0), node("b", 1, 0, "a")), W, H)
        val piece: UiRectF = plan.links.single().pieces.single()
        assertEquals(plan.rect("a").centerY, piece.centerY, 0.01f)
        assertTrue(piece.x < plan.rect("a").right && piece.right > plan.rect("b").x)
    }

    @Test
    fun Plan_OfAnEmptyTreeIsEmpty() {
        assertTrue(SkillTreeLayout.plan(emptyList(), W, H).nodes.isEmpty())
    }
}
