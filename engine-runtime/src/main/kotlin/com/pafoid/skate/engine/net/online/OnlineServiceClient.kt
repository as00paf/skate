package com.pafoid.skate.engine.net.online

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.URLEncoder

/** Bodies of the install and board routes. Golden copies: services/online/src/test/resources/api. */
@Serializable
internal data class InstallBody(val gameId: String, val name: String)

@Serializable
internal data class InstallCreatedBody(val installId: String, val token: String, val name: String)

@Serializable
internal data class NameBody(val name: String)

@Serializable
internal data class BoardDeclBody(
    val id: String,
    val order: String,
    val minScore: Long,
    val maxScore: Long,
    val display: String,
)

@Serializable
internal data class BoardsBody(val boards: List<BoardDeclBody>)

@Serializable
internal data class ScoreBody(val score: Long, val details: List<Int> = emptyList())

@Serializable
internal data class ScoreResultBody(val rank: Int, val best: Long, val improved: Boolean)

@Serializable
internal data class EntryBody(
    val rank: Int,
    val name: String,
    val score: Long,
    val details: List<Int> = emptyList(),
    val isMe: Boolean = false,
)

@Serializable
internal data class EntriesBody(val entries: List<EntryBody>)

@Serializable
internal data class BoardUpsertBody(val order: String, val minScore: Long, val maxScore: Long, val display: String)

@Serializable
internal data class ClearedBody(val cleared: Int)

@Serializable
internal data class ErrorBody(val error: String = "")

enum class OnlineFailure {
    /** No answer from the service: offline, a timeout, a failure (5xx), or a 401 something else on the way sent. */
    UNREACHABLE,

    /** 401 from the service itself: it does not know the install token (its database was reset). */
    UNAUTHORIZED,

    /** 403: banned, or locked after too many invalid scores. */
    FORBIDDEN,

    /** 404: unknown game or board (the boards were not synced). */
    NOT_FOUND,

    /** 400, 413, 422: the service refused the values (a name, a score out of bounds). */
    INVALID,

    /** 429, see [OnlineResult.Failed.retryAfterS]. */
    RATE_LIMITED,
}

sealed interface OnlineResult<out T> {
    data class Ok<T>(val value: T) : OnlineResult<T>

    /** [reason] is the service's own message when it sent one. */
    data class Failed(val kind: OnlineFailure, val reason: String, val retryAfterS: Int? = null) : OnlineResult<Nothing>
}

/** A token the service gave to a new install. */
data class OnlineInstall(val installId: String, val token: String, val name: String)

data class SubmittedScore(val rank: Int, val best: Long, val improved: Boolean)

data class BoardEntry(val rank: Int, val name: String, val score: Long, val details: List<Int>, val isMe: Boolean)

/** Typed calls of the Skate online service's install and leaderboard routes over [http], for game [gameId]. */
class OnlineServiceClient(private val http: OnlineHttp, val gameId: String) {
    internal val game get() = "/games/${pathSegment(gameId)}"

    suspend fun createInstall(name: String): OnlineResult<OnlineInstall> =
        call(OnlineRequest("POST", "/installs", encode(InstallBody.serializer(), InstallBody(gameId, name))),
            InstallCreatedBody.serializer()) { OnlineInstall(it.installId, it.token, it.name) }

    /** The name as the service cleaned it (trimmed, inner spaces collapsed). */
    suspend fun rename(token: String, name: String): OnlineResult<String> =
        call(OnlineRequest("PUT", "/installs/me/name", encode(NameBody.serializer(), NameBody(name)), token),
            NameBody.serializer()) { it.name }

    suspend fun boards(): OnlineResult<List<OnlineBoard>> =
        call(OnlineRequest("GET", "$game/boards"), BoardsBody.serializer()) { body ->
            body.boards.mapNotNull { it.toBoard() }
        }

    suspend fun submit(token: String, board: String, score: Long, details: List<Int>): OnlineResult<SubmittedScore> =
        call(OnlineRequest("POST", "$game/boards/${pathSegment(board)}/scores",
            encode(ScoreBody.serializer(), ScoreBody(score, details)), token), ScoreResultBody.serializer()) {
            SubmittedScore(it.rank, it.best, it.improved)
        }

    /** With a [token], the caller's own entry is marked [BoardEntry.isMe]. */
    suspend fun top(board: String, count: Int, token: String? = null): OnlineResult<List<BoardEntry>> =
        entries(OnlineRequest("GET", "$game/boards/${pathSegment(board)}/top?count=$count", bearer = token))

    suspend fun around(token: String, board: String, range: Int): OnlineResult<List<BoardEntry>> =
        entries(OnlineRequest("GET", "$game/boards/${pathSegment(board)}/around?range=$range", bearer = token))

    /**
     * Deletes every score of [board] for good, with the service admin's token, and gives how many went. After
     * [OnlineFailure.UNREACHABLE] the scores may be gone all the same: only the answer was lost.
     */
    suspend fun clearScores(adminToken: String, board: String): OnlineResult<Int> =
        call(OnlineRequest("DELETE", "/admin$game/boards/${pathSegment(board)}/scores", bearer = adminToken),
            ClearedBody.serializer()) { it.cleared }

    private suspend fun entries(request: OnlineRequest): OnlineResult<List<BoardEntry>> =
        call(request, EntriesBody.serializer()) { body ->
            body.entries.map { BoardEntry(it.rank, it.name, it.score, it.details, it.isMe) }
        }

    private suspend fun <B, T> call(
        request: OnlineRequest,
        serializer: KSerializer<B>,
        map: (B) -> T,
    ): OnlineResult<T> = when (val r = raw(request)) {
        is OnlineResult.Failed -> r
        is OnlineResult.Ok -> try {
            OnlineResult.Ok(map(serviceJson.decodeFromString(serializer, r.value)))
        } catch (e: IllegalArgumentException) { // SerializationException is one
            OnlineResult.Failed(OnlineFailure.UNREACHABLE, "The online service sent an unreadable answer: ${e.message}")
        }
    }

    /** The answer's body, or the failure its status means. */
    internal suspend fun raw(request: OnlineRequest): OnlineResult<String> = try {
        val response = http.send(request)
        if (response.status in 200..299) OnlineResult.Ok(response.body) else failure(response)
    } catch (e: IOException) {
        OnlineResult.Failed(OnlineFailure.UNREACHABLE, "$UNREACHABLE (${e.message ?: e::class.simpleName}).")
    }
}

private const val UNREACHABLE = "The online service is unreachable"
private const val DEFAULT_RETRY_S = 60
internal val serviceJson = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

/** The service's own message, null when the body is not one of its errors (a proxy or a sign-in page answered). */
private val OnlineResponse.serviceError: String?
    get() = runCatching { serviceJson.decodeFromString(ErrorBody.serializer(), body).error }.getOrNull()
        ?.takeIf { it.isNotBlank() }

/** True when the service itself says that the install token is not valid: only then is a token replaced. */
internal val OnlineResponse.refusesToken: Boolean get() = status == HTTP_UNAUTHORIZED && serviceError != null

private const val HTTP_UNAUTHORIZED = 401

private fun failure(response: OnlineResponse): OnlineResult.Failed {
    val message = response.serviceError
    fun failed(kind: OnlineFailure, fallback: String, retryAfterS: Int? = null) =
        OnlineResult.Failed(kind, message ?: fallback, retryAfterS)
    return when (response.status) {
        401 -> if (response.refusesToken) {
            failed(OnlineFailure.UNAUTHORIZED, "The online service does not know this install.")
        } else {
            failed(OnlineFailure.UNREACHABLE, "$UNREACHABLE (HTTP 401 from something else).")
        }
        403 -> failed(OnlineFailure.FORBIDDEN, "The online service refused this install.", response.retryAfterS)
        404 -> failed(OnlineFailure.NOT_FOUND, "Unknown game or board on the online service.")
        400, 413, 422 -> failed(OnlineFailure.INVALID, "The online service refused the values.")
        429 -> failed(OnlineFailure.RATE_LIMITED, "Too many requests.", response.retryAfterS ?: DEFAULT_RETRY_S)
        else -> OnlineResult.Failed(OnlineFailure.UNREACHABLE, "$UNREACHABLE (HTTP ${response.status}).")
    }
}

internal fun <B> encode(serializer: KSerializer<B>, body: B): String = serviceJson.encodeToString(serializer, body)

internal fun pathSegment(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

private fun BoardDeclBody.toBoard(): OnlineBoard? {
    val o = BoardOrder.entries.firstOrNull { it.wire == order } ?: return null
    val d = BoardDisplay.entries.firstOrNull { it.wire == display } ?: BoardDisplay.NUMBER
    return OnlineBoard(id, o, minScore, maxScore, d)
}

internal val BoardOrder.wire: String get() = if (this == BoardOrder.ASCENDING) "ascending" else "descending"

internal val BoardDisplay.wire: String get() = if (this == BoardDisplay.TIME_MS) "timeMs" else "number"
