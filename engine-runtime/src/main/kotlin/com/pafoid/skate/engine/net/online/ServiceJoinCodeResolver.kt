package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.net.JoinCodeFailure
import com.pafoid.skate.engine.net.JoinCodeRequest
import com.pafoid.skate.engine.net.JoinCodeResolver
import com.pafoid.skate.engine.net.JoinCodeResult
import com.pafoid.skate.engine.net.JoinMessages
import com.pafoid.skate.engine.net.PublishedJoinCode
import com.pafoid.skate.engine.net.ResolvedJoinCode
import com.pafoid.skate.engine.net.joinCandidates
import kotlinx.serialization.Serializable
import java.io.IOException

/** Request and response bodies of the code routes. Golden copies: services/online/src/test/resources/api. */
@Serializable
internal data class CodeRegisterBody(
    val port: Int,
    val protocol: Int,
    val lanAddresses: List<String>,
    /** The code the host had before it expired; the service gives it back when it is still free. */
    val code: String? = null,
)

@Serializable
internal data class CodeRegisteredBody(val code: String, val publicAddress: String? = null, val ttlS: Int)

@Serializable
internal data class CodeLookupBody(
    val publicAddress: String,
    val port: Int,
    val protocol: Int,
    val lanAddresses: List<String> = emptyList(),
    val yourAddress: String? = null,
)

/** The install token of the game's online identity on the service. */
fun interface InstallTokens {
    /** The current token, registering the install on first use; null when the service gave none. */
    suspend fun token(): String?

    /** A new token after the service said that it does not know [refused]; null when there is none. */
    suspend fun renew(refused: String): String? = null
}

/**
 * [JoinCodeResolver] over the Skate online service. [tokens] gives the install token; without one, hosting by code
 * fails with [JoinCodeFailure.UNAVAILABLE]. A token the service does not know is replaced once and the request sent
 * again. Resolving needs no token.
 */
class ServiceJoinCodeResolver(
    private val http: OnlineHttp,
    private val gameId: String,
    private val tokens: InstallTokens = InstallTokens { null },
) : JoinCodeResolver {
    private val base get() = "/games/${pathSegment(gameId)}/codes"

    override suspend fun publish(request: JoinCodeRequest): JoinCodeResult<PublishedJoinCode> {
        val body = serviceJson.encodeToString(CodeRegisterBody.serializer(),
            CodeRegisterBody(request.port, request.protocol, request.lanAddresses, request.preferredCode))
        return signed(OnlineRequest("POST", base, body), code = null) { text ->
            val r = serviceJson.decodeFromString(CodeRegisteredBody.serializer(), text)
            PublishedJoinCode(r.code, r.publicAddress, r.ttlS)
        }
    }

    override suspend fun heartbeat(code: String): JoinCodeResult<Unit> =
        signed(OnlineRequest("PUT", "$base/${pathSegment(code)}"), code) { }

    override suspend fun unpublish(code: String): JoinCodeResult<Unit> =
        signed(OnlineRequest("DELETE", "$base/${pathSegment(code)}"), code) { }

    override suspend fun resolve(code: String): JoinCodeResult<ResolvedJoinCode> =
        call(OnlineRequest("GET", "$base/${pathSegment(code)}"), code) { text ->
            val r = serviceJson.decodeFromString(CodeLookupBody.serializer(), text)
            val candidates = joinCandidates(r.publicAddress, r.lanAddresses, r.yourAddress, r.port)
            ResolvedJoinCode(code, r.protocol, r.port, candidates)
        }

    private suspend fun <T> signed(
        request: OnlineRequest,
        code: String?,
        parse: (String) -> T,
    ): JoinCodeResult<T> {
        val token = tokens.token() ?: return noIdentity()
        return attempt {
            val first = http.send(request.copy(bearer = token))
            val renewed = if (first.refusesToken) tokens.renew(token) else null
            answer(if (renewed == null) first else http.send(request.copy(bearer = renewed)), code, parse)
        }
    }

    private suspend fun <T> call(request: OnlineRequest, code: String?, parse: (String) -> T): JoinCodeResult<T> =
        attempt { answer(http.send(request), code, parse) }

    private inline fun <T> attempt(send: () -> JoinCodeResult<T>): JoinCodeResult<T> = try {
        send()
    } catch (e: IOException) {
        failed(JoinCodeFailure.UNAVAILABLE, "$UNREACHABLE (${e.message ?: e::class.simpleName})")
    }

    private fun <T> answer(response: OnlineResponse, code: String?, parse: (String) -> T): JoinCodeResult<T> {
        val status = response.status
        return when (status) {
            in 200..299 -> try {
                JoinCodeResult.Ok(parse(response.body))
            } catch (e: IllegalArgumentException) { // SerializationException is one
                failed(JoinCodeFailure.UNAVAILABLE, "The online service sent an unreadable answer (${e.message}).")
            }
            404 -> failed(JoinCodeFailure.NOT_FOUND, code?.let(JoinMessages::codeNotFound) ?: "Unknown game $gameId.")
            401 -> if (response.refusesToken) refused(status) else failed(JoinCodeFailure.UNAVAILABLE, "$UNREACHABLE.")
            403 -> refused(status)
            429 -> {
                val wait = response.retryAfterS ?: DEFAULT_RETRY_S
                JoinCodeResult.Failed(JoinCodeFailure.RATE_LIMITED, "Too many attempts. Try again in $wait s.", wait)
            }
            else -> failed(JoinCodeFailure.UNAVAILABLE, "$UNREACHABLE (HTTP $status).")
        }
    }

    private companion object {
        const val UNREACHABLE = "The online service is unreachable"
        const val DEFAULT_RETRY_S = 60
    }
}

private fun failed(kind: JoinCodeFailure, reason: String) = JoinCodeResult.Failed(kind, reason)

private fun refused(status: Int) =
    failed(JoinCodeFailure.REFUSED, "The online service refused this game install (HTTP $status).")

private fun noIdentity() = failed(
    JoinCodeFailure.UNAVAILABLE,
    "The online service gave this game no identity yet, so it cannot publish a join code.",
)
