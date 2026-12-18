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
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.URLEncoder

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

/**
 * [JoinCodeResolver] over the Skate online service. [token] gives the install token (`POST /installs`, the game's
 * online identity); null means no identity yet, so hosting by code fails with
 * [JoinCodeFailure.REFUSED]. Resolving needs no token.
 */
class ServiceJoinCodeResolver(
    private val http: OnlineHttp,
    private val gameId: String,
    private val token: suspend () -> String? = { null },
) : JoinCodeResolver {
    private val base get() = "/games/${segment(gameId)}/codes"

    override suspend fun publish(request: JoinCodeRequest): JoinCodeResult<PublishedJoinCode> {
        val bearer = token() ?: return noIdentity()
        val body = json.encodeToString(CodeRegisterBody.serializer(),
            CodeRegisterBody(request.port, request.protocol, request.lanAddresses, request.preferredCode))
        return call(OnlineRequest("POST", base, body, bearer), code = null) { text ->
            val r = json.decodeFromString(CodeRegisteredBody.serializer(), text)
            PublishedJoinCode(r.code, r.publicAddress, r.ttlS)
        }
    }

    override suspend fun heartbeat(code: String): JoinCodeResult<Unit> {
        val bearer = token() ?: return noIdentity()
        return call(OnlineRequest("PUT", "$base/${segment(code)}", bearer = bearer), code) { }
    }

    override suspend fun unpublish(code: String): JoinCodeResult<Unit> {
        val bearer = token() ?: return noIdentity()
        return call(OnlineRequest("DELETE", "$base/${segment(code)}", bearer = bearer), code) { }
    }

    override suspend fun resolve(code: String): JoinCodeResult<ResolvedJoinCode> =
        call(OnlineRequest("GET", "$base/${segment(code)}"), code) { text ->
            val r = json.decodeFromString(CodeLookupBody.serializer(), text)
            val candidates = joinCandidates(r.publicAddress, r.lanAddresses, r.yourAddress, r.port)
            ResolvedJoinCode(code, r.protocol, r.port, candidates)
        }

    private suspend fun <T> call(request: OnlineRequest, code: String?, parse: (String) -> T): JoinCodeResult<T> {
        val response = try {
            http.send(request)
        } catch (e: IOException) {
            return failed(JoinCodeFailure.UNAVAILABLE, "$UNREACHABLE (${e.message ?: e::class.simpleName})")
        }
        val status = response.status
        return when (status) {
            in 200..299 -> try {
                JoinCodeResult.Ok(parse(response.body))
            } catch (e: IllegalArgumentException) { // SerializationException is one
                failed(JoinCodeFailure.UNAVAILABLE, "The online service sent an unreadable answer (${e.message}).")
            }
            404 -> failed(JoinCodeFailure.NOT_FOUND, code?.let(JoinMessages::codeNotFound) ?: "Unknown game $gameId.")
            401, 403 -> failed(JoinCodeFailure.REFUSED, "The online service refused this game install (HTTP $status).")
            429 -> {
                val wait = response.retryAfterS ?: DEFAULT_RETRY_S
                JoinCodeResult.Failed(JoinCodeFailure.RATE_LIMITED, "Too many attempts. Try again in $wait s.", wait)
            }
            else -> failed(JoinCodeFailure.UNAVAILABLE, "$UNREACHABLE (HTTP $status).")
        }
    }

    private fun failed(kind: JoinCodeFailure, reason: String) = JoinCodeResult.Failed(kind, reason)

    private fun noIdentity() =
        failed(JoinCodeFailure.REFUSED, "This game has no online identity yet, so it cannot publish a join code.")

    private companion object {
        const val UNREACHABLE = "The online service is unreachable"
        const val DEFAULT_RETRY_S = 60
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

        fun segment(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    }
}
