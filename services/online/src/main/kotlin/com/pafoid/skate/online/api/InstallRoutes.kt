package com.pafoid.skate.online.api

import com.pafoid.skate.online.OnlineService
import com.pafoid.skate.online.limits.NameCheck
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import java.util.UUID

/** Anonymous identity: `POST /installs`, `PUT /installs/me/name`, and `GET /ip` to check the proxy setup. */
fun Route.installRoutes(service: OnlineService) {
    post("/installs") {
        call.admit(service, service.limits.installs)
        val body = call.receiveJson(InstallRequest.serializer())
        if (!isValidId(body.gameId) || !service.store.gameExists(body.gameId)) notFound("Unknown game ${body.gameId}.")
        val name = validName(service, body.name)
        val id = UUID.randomUUID()
        val token = service.newToken()
        service.store.createInstall(id, body.gameId, OnlineService.tokenHash(token), name, service.clock.millis())
        val response = InstallResponse(id.toString(), token, name)
        call.respondJson(InstallResponse.serializer(), response, HttpStatusCode.Created)
    }

    put("/installs/me/name") {
        call.admit(service, service.limits.names)
        val install = call.requireInstall(service)
        val name = validName(service, call.receiveJson(NameRequest.serializer()).name)
        val wait = service.limits.namesPerInstall.acquire(install.id.toString())
        if (wait > 0) tooMany(wait)
        service.store.rename(install.id, name)
        call.respondJson(NameResponse.serializer(), NameResponse(name))
    }

    get("/ip") {
        val ip = call.admit(service, service.limits.reads)
        call.respondJson(AddressResponse.serializer(), AddressResponse(ip))
    }
}

private fun validName(service: OnlineService, raw: String): String = when (val check = service.names.check(raw)) {
    is NameCheck.Ok -> check.name
    is NameCheck.Invalid -> throw HttpError(HttpStatusCode.UnprocessableEntity, check.reason)
}
