package com.pafoid.skate.online.api

import com.pafoid.skate.online.OnlineService
import com.pafoid.skate.online.codes.HostAddress
import com.pafoid.skate.online.codes.HostCheck
import com.pafoid.skate.online.codes.JoinCodeRegistry
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import java.util.UUID

const val MAX_LAN_ADDRESSES = 8
private const val MAX_PORT = 65_535
private val IP_LITERAL = Regex("[0-9A-Fa-f:.%]{2,45}")

/**
 * Join codes: a host registers where it listens and gets a 6-character code; joiners resolve it. Codes are
 * in memory and expire [JoinCodeRegistry.ttlMs] after the host's last heartbeat.
 */
fun Route.codeRoutes(service: OnlineService) {
    route("/games/{g}/codes") {
        post {
            val ip = call.admit(service, service.limits.codeRegisters)
            val gameId = call.pathId("g")
            val install = call.requireInstall(service, gameId)
            val body = call.receiveJson(CodeRegisterRequest.serializer())
            if (body.port !in 1..MAX_PORT) badRequest("Invalid port.")
            if (body.protocol < 0) badRequest("Invalid protocol.")
            if (body.lanAddresses.size > MAX_LAN_ADDRESSES || body.lanAddresses.any { !IP_LITERAL.matches(it) }) {
                badRequest("lanAddresses holds at most $MAX_LAN_ADDRESSES IP addresses.")
            }
            val host = HostAddress(ip, body.port, body.protocol, body.lanAddresses)
            val entry = service.codes.register(gameId, install.id, host, body.code)
                ?: throw HttpError(HttpStatusCode.ServiceUnavailable, "No join code is free right now.")
            val response = CodeRegisterResponse(entry.code, ip, (service.codes.ttlMs / MS_PER_S).toInt())
            call.respondJson(CodeRegisterResponse.serializer(), response, HttpStatusCode.Created)
        }
        put("/{code}") { hostAction(call, service, service.codes::heartbeat) }
        delete("/{code}") { hostAction(call, service, service.codes::remove) }
        get("/{code}") {
            val ip = call.admit(service, service.limits.codeLookups)
            val gameId = call.pathId("g")
            val code = JoinCodeRegistry.normalize(call.parameters["code"].orEmpty())
            val entry = code?.let { service.codes.lookup(gameId, it) } ?: notFound("No game has this code.")
            val host = entry.host
            val body = CodeLookupResponse(host.publicAddress, host.port, host.protocol, host.lanAddresses, ip)
            call.respondJson(CodeLookupResponse.serializer(), body)
        }
    }
}

/** Heartbeat and unpublish: `204`, `404` when the code expired, `403` when another install holds it. */
private suspend fun hostAction(
    call: ApplicationCall,
    service: OnlineService,
    action: (String, String, UUID) -> HostCheck,
) {
    call.admit(service, service.limits.codeHosting)
    val gameId = call.pathId("g")
    val install = call.requireInstall(service, gameId)
    val code = JoinCodeRegistry.normalize(call.parameters["code"].orEmpty()) ?: notFound("No game has this code.")
    when (action(gameId, code, install.id)) {
        HostCheck.OK -> call.respond(HttpStatusCode.NoContent)
        HostCheck.NOT_FOUND -> notFound("The code expired.")
        HostCheck.FORBIDDEN -> forbidden("Another install holds this code.")
    }
}

private const val MS_PER_S = 1000L
