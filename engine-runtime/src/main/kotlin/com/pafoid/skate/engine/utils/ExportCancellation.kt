package com.pafoid.skate.engine.utils

/** Thrown inside an export that was cancelled; [ProjectExporter.export] returns [ExportFailure.CANCELLED] for it. */
class ExportCancelledException : RuntimeException("Export cancelled")

/**
 * Stops a running export from another thread. The export ends at its next [check] and leaves the previous one in place;
 * once the new files are in place it is too late, and the export succeeds.
 */
class ExportCancellation {
    private val processes = LinkedHashSet<() -> Unit>()

    @Volatile
    var isCancelled = false
        private set

    fun cancel() {
        val running = synchronized(processes) {
            isCancelled = true
            processes.toList().also { processes.clear() }
        }
        running.forEach { it() }
    }

    /** Throws [ExportCancelledException] after [cancel]. */
    fun check() {
        if (isCancelled) throw ExportCancelledException()
    }

    /** Runs [block], which waits for another process; [cancel] calls [stop] at once, on the thread that cancels. */
    fun <T> stopping(stop: () -> Unit, block: () -> T): T {
        val tooLate = synchronized(processes) {
            if (!isCancelled) processes += stop
            isCancelled
        }
        if (tooLate) stop()
        try {
            return block()
        } finally {
            synchronized(processes) { processes -= stop }
        }
    }
}
