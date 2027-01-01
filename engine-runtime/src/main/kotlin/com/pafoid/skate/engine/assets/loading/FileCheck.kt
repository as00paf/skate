package com.pafoid.skate.engine.assets.loading

/** Looks at files on a worker and gives what it found back to the main thread. One look at a time. */
internal class FileCheck<T : Any> {
    private class Look<T> {
        @Volatile
        var found: Result<T>? = null
    }

    private var current: Look<T>? = null

    /** [run] takes the work to a worker, or does it at once. Does nothing while the look before is not taken. */
    fun start(run: (() -> Unit) -> Unit, look: () -> T) {
        if (current != null) return
        val started = Look<T>().also { current = it }
        run { started.found = runCatching(look) }
    }

    /** What the last look found, once; null while it is not done, or when it failed. */
    fun take(): T? {
        val found = current?.found ?: return null
        current = null
        return found.getOrNull()
    }

    /** What a look that is not done yet finds is ignored. */
    fun drop() {
        current = null
    }
}
