package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.net.online.GameLeaderboards

/**
 * Runs the answers of the scripts' `ctx.leaderboards` calls ([calls]) by pumping the engine's client
 * ([leaderboards], read only while a call waits, so a run without calls starts no client). Play's `PlatformSystem`
 * pumps the client too; a run without it (headless, tests) relies on this one. [report] gets a warning (null error)
 * or a failure of the client, which never stops the scripts.
 */
class OnlineAnswers(
    private val calls: PendingOnlineCalls,
    private val leaderboards: () -> GameLeaderboards,
    private val report: (message: String, error: Exception?) -> Unit,
) {
    /**
     * Pumps once; with [wait], keeps pumping until every call has its answer or [waitMillis] passed, then forgets
     * the calls still unanswered (one warning) so a dead client cannot stall every frame.
     */
    // A broken engine client must not stop the scripts: it is reported and the frame goes on.
    @Suppress("TooGenericExceptionCaught")
    fun run(wait: Boolean, waitMillis: Long) {
        if (calls.count == 0) return
        try {
            leaderboards().pump()
            if (!wait) return
            val deadline = System.nanoTime() + waitMillis * NANOS_PER_MILLI
            while (calls.count > 0 && System.nanoTime() < deadline) {
                Thread.sleep(POLL_MS)
                leaderboards().pump()
            }
            if (calls.count > 0) {
                report("Leaderboards: ${calls.count} call(s) unanswered after $waitMillis ms; not waiting", null)
                calls.forget()
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            calls.forget()
        } catch (e: Exception) {
            report("Leaderboards: could not run the answers", e)
        }
    }

    companion object {
        /** The default wait: past the online client's own 8 s answer timeout, after which the local board answers. */
        const val WAIT_MS = 10_000L
        private const val POLL_MS = 2L
        private const val NANOS_PER_MILLI = 1_000_000L
    }
}
