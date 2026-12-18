package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.net.JoinCodeFailure
import com.pafoid.skate.engine.net.JoinCodeRequest
import com.pafoid.skate.engine.net.JoinCodeResolver
import com.pafoid.skate.engine.net.JoinCodeResult
import com.pafoid.skate.engine.net.PublishedJoinCode
import kotlinx.coroutines.delay

/**
 * The code of one hosted game: [publish] when hosting starts, [runHeartbeats] in the session's scope
 * while it lasts (cancel it on leave), [unpublish] on leave. A code the service forgot (it expired, or the service
 * restarted) or gave to another host is published again, asking for the same code; [onCodeChanged] reports a
 * different one.
 */
class HostedJoinCode(
    private val resolver: JoinCodeResolver,
    private val request: JoinCodeRequest,
    private val heartbeatIntervalMs: Long = HEARTBEAT_INTERVAL_MS,
    private val onCodeChanged: (String) -> Unit = {},
) {
    /** The live code, null before [publish] succeeded and after [unpublish]. */
    @Volatile
    var code: String? = null
        private set

    /** Reason of the last failed request, null after a success. */
    @Volatile
    var lastFailure: String? = null
        private set

    suspend fun publish(): JoinCodeResult<PublishedJoinCode> = register(preferred = null)

    /** One heartbeat; returns false when the code is lost (it could not be published again). */
    suspend fun beat(): Boolean {
        val current = code ?: return false
        return when (val r = resolver.heartbeat(current)) {
            is JoinCodeResult.Ok -> { lastFailure = null; true }
            is JoinCodeResult.Failed -> when (r.kind) {
                // Expired, or after a service restart another host took it (403): publish again, same code if free
                JoinCodeFailure.NOT_FOUND, JoinCodeFailure.REFUSED ->
                    code == current && register(preferred = current) is JoinCodeResult.Ok
                // The service is asleep or busy: keep the code and try at the next beat (it lives 90 s, 3 beats)
                else -> { lastFailure = r.reason; true }
            }
        }
    }

    /** Beats every [heartbeatIntervalMs] until cancelled or [unpublish]ed. */
    suspend fun runHeartbeats() {
        while (code != null) {
            delay(heartbeatIntervalMs)
            if (code == null) return
            beat()
        }
    }

    suspend fun unpublish() {
        val current = code ?: return
        code = null
        (resolver.unpublish(current) as? JoinCodeResult.Failed)?.let { lastFailure = it.reason }
    }

    private suspend fun register(preferred: String?): JoinCodeResult<PublishedJoinCode> {
        val r = resolver.publish(request.copy(preferredCode = preferred))
        when (r) {
            is JoinCodeResult.Ok -> {
                code = r.value.code
                lastFailure = null
                if (preferred != null && r.value.code != preferred) onCodeChanged(r.value.code)
            }
            is JoinCodeResult.Failed -> lastFailure = r.reason
        }
        return r
    }

    companion object {
        /** The service drops a code 90 s after its last heartbeat. */
        const val HEARTBEAT_INTERVAL_MS = 30_000L
    }
}
