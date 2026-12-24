package com.pafoid.skate.editor.vcs

import com.pafoid.skate.editor.imgui.data.Theme
import org.joml.Vector4f

object CommitGraph {
    data class Row(val lane: Int, val up: List<Int>, val down: List<Int>, val through: List<Int>) {
        val width: Int get() = (listOf(lane) + up + down + through).max() + 1
    }

    fun layout(commits: List<VcsCommit>): List<Row> {
        val known = commits.map { it.id }.toSet()
        val lanes = mutableListOf<String?>()
        return commits.map { commit ->
            val up = lanes.indices.filter { lanes[it] == commit.id }
            val through = lanes.indices.filter { lanes[it] != null && it !in up }
            val lane = up.firstOrNull() ?: freeLane(lanes)
            up.forEach { lanes[it] = null }
            val down = mutableListOf<Int>()
            commit.parents.filter { it in known }.forEachIndexed { i, parent ->
                val existing = lanes.indexOf(parent)
                val target = when {
                    i == 0 -> lane
                    existing >= 0 -> existing
                    else -> freeLane(lanes)
                }
                lanes.setOrAdd(target, parent)
                down += target
            }
            while (lanes.isNotEmpty() && lanes.last() == null) lanes.removeAt(lanes.size - 1)
            Row(lane, up, down.distinct(), through)
        }
    }

    private fun freeLane(lanes: List<String?>): Int = lanes.indexOfFirst { it == null }.let { if (it < 0) lanes.size else it }

    private fun MutableList<String?>.setOrAdd(index: Int, value: String) {
        while (size <= index) add(null)
        this[index] = value
    }
}

object GraphStyle {
    fun palette(theme: Theme): List<Vector4f> = listOf(theme.accent, theme.success, theme.danger, theme.accentHover, theme.textDisabled)

    fun laneColor(lane: Int, theme: Theme): Vector4f = palette(theme).let { it[Math.floorMod(lane, it.size)] }

    fun tagColor(current: Boolean, theme: Theme): Vector4f = if (current) theme.warning else theme.accent
}

object GitLogFilter {
    fun reachable(commits: List<VcsCommit>, tip: String): Set<String> {
        val byId = commits.associateBy { it.id }
        val seen = mutableSetOf<String>()
        val stack = ArrayDeque(listOf(tip))
        while (stack.isNotEmpty()) {
            val id = stack.removeLast()
            if (!seen.add(id)) continue
            byId[id]?.parents?.forEach { stack.addLast(it) }
        }
        return seen.filterTo(mutableSetOf()) { it in byId }
    }

    fun apply(commits: List<VcsCommit>, branches: VcsBranches?, branch: String?, text: String): List<VcsCommit> {
        val tip = branch?.let { branches?.tips?.get(it) }
        val onBranch = if (branch == null) commits else if (tip == null) emptyList() else reachable(commits, tip).let { ids -> commits.filter { it.id in ids } }
        val q = text.trim().lowercase()
        if (q.isEmpty()) return onBranch
        return onBranch.filter { c -> c.message.lowercase().contains(q) || c.author.lowercase().contains(q) || c.id.startsWith(q) }
    }

    fun labels(branches: VcsBranches?): Map<String, List<String>> =
        branches?.tips.orEmpty().entries.groupBy({ it.value }, { it.key }).mapValues { (_, names) -> names.sorted() }
}

class ConflictPrompt {
    private var offered: Set<String> = emptySet()

    fun shouldOpen(conflicts: Collection<String>): Boolean {
        val now = conflicts.toSet()
        if (now.isEmpty()) {
            offered = emptySet()
            return false
        }
        val fresh = !offered.containsAll(now)
        offered = offered + now
        return fresh
    }
}
