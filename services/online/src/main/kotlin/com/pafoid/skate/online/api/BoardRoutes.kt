package com.pafoid.skate.online.api

import com.pafoid.skate.online.OnlineService
import com.pafoid.skate.online.store.Board
import com.pafoid.skate.online.store.ScoreEntry
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import java.util.UUID

const val MAX_DETAILS = 8
const val DEFAULT_TOP = 10
const val MAX_TOP = 100
const val DEFAULT_RANGE = 4
const val MAX_RANGE = 25

/** Leaderboards: declared boards, best score per install, top and around-me pages. */
fun Route.boardRoutes(service: OnlineService) {
    route("/games/{g}/boards") {
        get {
            call.admit(service, service.limits.reads)
            val gameId = call.pathId("g")
            if (!service.store.gameExists(gameId)) notFound("Unknown game $gameId.")
            val boards = service.store.boards(gameId).map { it.toBody() }
            call.respondJson(BoardsResponse.serializer(), BoardsResponse(boards))
        }
        post("/{b}/scores") { submitScore(call, service) }
        get("/{b}/top") {
            call.admit(service, service.limits.reads)
            val board = call.board(service)
            val me = call.optionalInstall(service)?.id
            val count = call.request.queryParameters["count"]?.toIntOrNull() ?: DEFAULT_TOP
            val entries = service.store.page(board, 0, count.coerceIn(1, MAX_TOP))
            call.respondJson(EntriesResponse.serializer(), EntriesResponse(entries.map { it.toBody(me) }))
        }
        get("/{b}/around") {
            call.admit(service, service.limits.reads)
            val board = call.board(service)
            val me = call.requireInstall(service, board.gameId).id
            val range = (call.request.queryParameters["range"]?.toIntOrNull() ?: DEFAULT_RANGE).coerceIn(0, MAX_RANGE)
            val rank = service.store.rank(board, me)
            val entries = rank?.let { service.store.page(board, maxOf(0, it - 1 - range), 2 * range + 1) }.orEmpty()
            call.respondJson(EntriesResponse.serializer(), EntriesResponse(entries.map { it.toBody(me) }))
        }
    }
}

/**
 * `POST /games/{g}/boards/{b}/scores`. A score outside the board's bounds is `422` and counts against the install;
 * enough of them in a day lock its writes.
 */
private suspend fun submitScore(call: ApplicationCall, service: OnlineService) {
    call.admit(service, service.limits.submits)
    val board = call.board(service)
    val install = call.requireInstall(service, board.gameId)
    val key = install.id.toString()
    val locked = service.limits.violations.lockedForS(key)
    if (locked > 0) {
        throw HttpError(HttpStatusCode.Forbidden, "Too many invalid scores. Try again in $locked s.", locked)
    }
    val wait = service.limits.submitsPerInstall.acquire(key)
    if (wait > 0) tooMany(wait)
    val body = call.receiveJson(ScoreRequest.serializer())
    if (body.details.size > MAX_DETAILS) badRequest("At most $MAX_DETAILS details.")
    if (body.score < board.minScore || body.score > board.maxScore) {
        service.limits.violations.record(key)
        val bounds = "[${board.minScore}, ${board.maxScore}]"
        throw HttpError(HttpStatusCode.UnprocessableEntity, "Score out of bounds $bounds.")
    }
    val result = service.store.submit(board, install.id, body.score, body.details, service.clock.millis())
    val rank = service.store.rank(board, install.id) ?: 0
    call.respondJson(ScoreResponse.serializer(), ScoreResponse(rank, result.best, result.improved))
}

/** The declared board of the path's `{g}` and `{b}`, or `404`. */
internal fun ApplicationCall.board(service: OnlineService): Board {
    val gameId = pathId("g")
    val boardId = pathId("b")
    return service.store.board(gameId, boardId) ?: notFound("Unknown board $boardId of game $gameId.")
}

fun Board.toBody() = BoardBody(id, order.wire, minScore, maxScore, display)

private fun ScoreEntry.toBody(me: UUID?) = EntryBody(rank, name, score, details, isMe = installId == me)
