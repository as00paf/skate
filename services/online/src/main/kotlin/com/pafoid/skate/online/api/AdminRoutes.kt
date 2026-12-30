package com.pafoid.skate.online.api

import com.pafoid.skate.online.OnlineService
import com.pafoid.skate.online.store.Board
import com.pafoid.skate.online.store.SortOrder
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import java.util.UUID

val DISPLAYS = setOf("number", "timeMs")

/**
 * Admin routes, protected by `ADMIN_TOKEN` (`Authorization: Bearer`): games and boards come only from here
 * (`skate online sync-boards`), clearing a board's scores, and bans. Off when the service has no admin token.
 */
fun Route.adminRoutes(service: OnlineService) {
    route("/admin") {
        put("/games/{g}") {
            call.requireAdmin(service)
            service.store.upsertGame(call.pathId("g"), service.clock.millis())
            call.respond(HttpStatusCode.NoContent)
        }
        put("/games/{g}/boards/{b}") {
            call.requireAdmin(service)
            val gameId = call.pathId("g")
            val boardId = call.pathId("b")
            val body = call.receiveJson(BoardUpsertRequest.serializer())
            val order = SortOrder.parse(body.order) ?: badRequest("order is ascending or descending.")
            if (body.display !in DISPLAYS) badRequest("display is one of ${DISPLAYS.joinToString()}.")
            if (body.minScore > body.maxScore) badRequest("minScore is above maxScore.")
            val board = Board(gameId, boardId, order, body.minScore, body.maxScore, body.display)
            service.store.upsertBoard(board, service.clock.millis())
            call.respondJson(BoardBody.serializer(), board.toBody())
        }
        delete("/games/{g}/boards/{b}/scores") {
            call.requireAdmin(service)
            val cleared = service.store.clearScores(call.board(service))
            call.respondJson(ClearScoresResponse.serializer(), ClearScoresResponse(cleared))
        }
        post("/bans") {
            call.requireAdmin(service)
            val body = call.receiveJson(BanRequest.serializer())
            if (body.installId == null && body.ip == null) badRequest("Give installId, ip or both.")
            body.installId?.let { text ->
                val id = runCatching { UUID.fromString(text) }.getOrNull() ?: badRequest("Invalid installId.")
                if (!service.store.setInstallBanned(id, body.banned)) notFound("Unknown install $text.")
            }
            body.ip?.let { service.setIpBanned(it.trim(), body.banned) }
            call.respond(HttpStatusCode.NoContent)
        }
    }
}

private fun ApplicationCall.requireAdmin(service: OnlineService) {
    admit(service, service.limits.admin)
    if (!service.adminEnabled) forbidden("Admin routes are off: the service has no ADMIN_TOKEN.")
    val token = request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?.trim()
    if (token.isNullOrEmpty() || !service.isAdmin(token)) unauthorized("Admin token required.")
}
