package com.pafoid.skate.engine.render.graph

import java.util.PriorityQueue

/** What one pass declares, copied from the pass when the graph compiles. */
internal class PassDeclaration(
    val name: String,
    val reads: List<String>,
    /** Reads that may have no writer (shadow maps on a device without them). */
    val optionalReads: Set<String>,
    val writes: List<String>,
)

/**
 * @param order Declaration indices in execution order.
 * @param problems Empty when the graph is valid.
 */
internal class CompiledOrder(val order: IntArray, val problems: List<String>)

/**
 * Pure: orders, validates and culls passes from their declared reads and writes. Each write
 * makes a new version of its resource; the writers of one resource keep their declared order.
 */
internal object RenderGraphCompiler {

    fun order(passes: List<PassDeclaration>): CompiledOrder {
        val edges = Edges(passes)
        for (i in passes.indices) {
            for (r in passes[i].reads) edges.read(i, r)
            for (w in passes[i].writes) edges.write(i, w)
        }
        return CompiledOrder(sort(passes, edges.successors, edges.problems), edges.problems)
    }

    /** Builds the edges in declaration order, one version per write. */
    private class Edges(private val passes: List<PassDeclaration>) {
        val successors = Array(passes.size) { LinkedHashSet<Int>() }
        val problems = ArrayList<String>()
        private val writersOf = HashMap<String, MutableList<Int>>()
        private val lastWriter = HashMap<String, Int>()
        private val readersOfVersion = HashMap<String, MutableList<Int>>()

        init {
            passes.forEachIndexed { i, p -> p.writes.forEach { writersOf.getOrPut(it) { ArrayList() }.add(i) } }
        }

        fun read(i: Int, r: String) {
            val producer = lastWriter[r]
            if (producer != null) {
                successors[producer].add(i)
                readersOfVersion.getOrPut(r) { ArrayList() }.add(i)
            } else {
                readBeforeAnyWriter(i, r)
            }
        }

        private fun readBeforeAnyWriter(i: Int, r: String) {
            val pass = passes[i]
            val writers = writersOf[r]
            when {
                writers == null -> if (r !in pass.optionalReads) {
                    problems += "${pass.name} reads $r, which no pass writes"
                }
                readsOwnPreviousFrame(writers, i) -> Unit
                r in pass.writes -> {
                    val first = passes[writers.first { it != i }].name
                    problems += "${pass.name} reads and writes $r, but is declared before $first, " +
                        "the first other pass that writes it"
                }
                else -> successors[finalVersionWriter(writers)].add(i)
            }
        }

        private fun readsOwnPreviousFrame(writers: List<Int>, i: Int) = writers.size == 1 && writers[0] == i

        private fun finalVersionWriter(writers: List<Int>) = writers.last()

        fun write(i: Int, w: String) {
            lastWriter[w]?.let { successors[it].add(i) }
            readersOfVersion[w]?.let { readers ->
                for (reader in readers) if (reader != i) successors[reader].add(i)
                readers.clear()
            }
            lastWriter[w] = i
        }
    }

    /** Kahn's sort, ties by declaration index. Passes left in a cycle follow in declaration order. */
    private fun sort(
        passes: List<PassDeclaration>,
        successors: Array<LinkedHashSet<Int>>,
        problems: MutableList<String>,
    ): IntArray {
        val n = passes.size
        val indegree = IntArray(n)
        successors.forEach { s -> s.forEach { indegree[it]++ } }
        val ready = PriorityQueue<Int>()
        for (i in 0 until n) if (indegree[i] == 0) ready.add(i)
        val order = IntArray(n)
        val placed = BooleanArray(n)
        var count = 0
        while (ready.isNotEmpty()) {
            val i = ready.poll()
            order[count++] = i
            placed[i] = true
            for (s in successors[i]) if (--indegree[s] == 0) ready.add(s)
        }
        if (count < n) {
            val left = (0 until n).filter { !placed[it] }
            problems += "Cycle between ${left.joinToString { passes[it].name }}"
            left.forEach { order[count++] = it }
        }
        return order
    }

    /**
     * Fills [skipped] (indexed by declaration) for the enabled passes: a pass runs when it writes a resource demanded
     * by a later running pass or by the graph's [outputs]. A pass that declares no writes always runs. Disabled passes
     * are left false: they do not run anyway.
     */
    fun cull(
        passes: List<PassDeclaration>,
        order: IntArray,
        enabled: (Int) -> Boolean,
        outputs: Set<String>,
        skipped: BooleanArray,
    ) {
        val demanded = HashSet(outputs)
        for (k in order.indices.reversed()) {
            val i = order[k]
            val pass = passes[i]
            val runs = !enabled(i) || pass.writes.isEmpty() || pass.writes.any { it in demanded }
            skipped[i] = !runs
            if (runs && enabled(i)) {
                for (w in pass.writes) if (w !in pass.reads) demanded.remove(w)
                demanded.addAll(pass.reads)
            }
        }
    }
}
