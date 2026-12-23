package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.JoinCodeRequest
import com.pafoid.skate.engine.net.JoinCodeResult
import com.pafoid.skate.engine.net.JoinMessages
import com.pafoid.skate.engine.net.NetCause
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetFailure
import com.pafoid.skate.engine.net.PublishedJoinCode
import com.pafoid.skate.engine.net.ResolvedJoinCode
import com.pafoid.skate.engine.net.cause
import com.pafoid.skate.engine.net.online.HostedJoinCode
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * A session's requests to the join code service. They run in the service's scope; their results come back to the
 * session's thread through [SessionCore.post] and are ignored when the session moved on (left, or a new attempt).
 */
internal class SessionCodes(private val session: SessionCore) {
    private var attempt = 0
    private var hosted: HostedJoinCode? = null
    private var job: Job? = null

    fun newAttempt() {
        attempt++
    }

    fun publish(config: NetConfig, port: Int) {
        val service = session.joinCodes
        if (service == null) {
            session.log("online: no join code service, players join by address")
            return
        }
        val token = attempt
        val request = JoinCodeRequest(port, config.protocolVersion, service.lanAddresses())
        val code = HostedJoinCode(service.resolver, request) { changed ->
            onCurrent(token) { published(changed, null) }
        }
        hosted = code
        job = service.scope.launch {
            val r = code.publish()
            onCurrent(token) { onPublished(r) }
            if (r is JoinCodeResult.Ok) code.runHeartbeats()
        }
    }

    fun resolve(code: String) {
        val service = session.joinCodes ?: return
        val token = attempt
        job = service.scope.launch {
            val r = service.resolver.resolve(code)
            onCurrent(token) { onResolved(r) }
        }
    }

    /** Stops the heartbeats and takes the hosted code off the service. */
    fun end() {
        attempt++
        job?.cancel()
        job = null
        val code = hosted ?: return
        hosted = null
        session.joinCodes?.scope?.launch { code.unpublish() }
    }

    private fun onCurrent(token: Int, action: () -> Unit) = session.post { if (token == attempt) action() }

    private fun onPublished(r: JoinCodeResult<PublishedJoinCode>) = when (r) {
        is JoinCodeResult.Ok -> published(r.value.code, r.value.publicAddress)
        is JoinCodeResult.Failed -> {
            session.log("online: no join code: ${r.reason}")
            session.link.emit(CODE, mapOf("code" to null) + eventData(r.failure))
        }
    }

    private fun published(code: String, publicAddress: String?) {
        session.code = code
        if (publicAddress != null) session.publicAddress = publicAddress
        session.link.emit(CODE, mapOf("code" to code))
    }

    private fun onResolved(r: JoinCodeResult<ResolvedJoinCode>) {
        val resolved = (r as? JoinCodeResult.Ok)?.value
        val protocol = session.config().protocolVersion
        when {
            r is JoinCodeResult.Failed -> session.fail(r.failure)
            resolved == null -> Unit
            resolved.protocol != protocol -> session.fail(
                NetFailure(NetCause.VERSION_MISMATCH, JoinMessages.protocolMismatch(resolved.protocol, protocol)),
            )
            resolved.candidates.isEmpty() -> session.fail(
                NetFailure(NetCause.HOST_UNREACHABLE, JoinMessages.unreachableHost(resolved.port)),
            )
            else -> session.connect(resolved.candidates)
        }
    }
}

private val JoinCodeResult.Failed.failure: NetFailure get() = NetFailure(kind.cause, reason)
