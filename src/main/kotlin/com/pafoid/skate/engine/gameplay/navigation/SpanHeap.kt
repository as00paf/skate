package com.pafoid.skate.engine.gameplay.navigation

/** Binary min-heap of spans keyed by a float (duplicates allowed; stale entries are skipped by the caller). */
internal class SpanHeap {
    private var spans = IntArray(64)
    private var keys = FloatArray(64)
    private var size = 0

    fun isEmpty() = size == 0

    fun push(span: Int, key: Float) {
        if (size == spans.size) {
            spans = spans.copyOf(size * 2)
            keys = keys.copyOf(size * 2)
        }
        var i = size++
        while (i > 0) {
            val p = (i - 1) / 2
            if (keys[p] <= key) break
            spans[i] = spans[p]
            keys[i] = keys[p]
            i = p
        }
        spans[i] = span
        keys[i] = key
    }

    fun pop(): Int {
        val top = spans[0]
        size--
        if (size > 0) {
            val span = spans[size]
            val key = keys[size]
            var i = 0
            while (true) {
                var c = 2 * i + 1
                if (c >= size) break
                if (c + 1 < size && keys[c + 1] < keys[c]) c++
                if (keys[c] >= key) break
                spans[i] = spans[c]
                keys[i] = keys[c]
                i = c
            }
            spans[i] = span
            keys[i] = key
        }
        return top
    }
}
