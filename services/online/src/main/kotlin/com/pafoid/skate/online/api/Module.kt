package com.pafoid.skate.online.api

import com.pafoid.skate.online.OnlineService
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import org.slf4j.event.Level

/** The whole service: plugins, `/healthz` and the `/v1` routes. Tests run it in-process with `testApplication`. */
fun Application.onlineModule(service: OnlineService) {
    install(CallLogging) {
        level = Level.INFO
        // The method, path, query and status only: never the Authorization header
        filter { it.request.path() != "/healthz" }
    }
    install(StatusPages) {
        exception<HttpError> { call, e ->
            e.retryAfterS?.let { call.response.header(HttpHeaders.RetryAfter, it.toString()) }
            call.respondJson(ErrorResponse.serializer(), ErrorResponse(e.message), e.status)
        }
        exception<Throwable> { call, e ->
            call.application.environment.log.error("Unhandled error on ${call.request.path()}", e)
            val body = ErrorResponse("Internal error.")
            call.respondJson(ErrorResponse.serializer(), body, HttpStatusCode.InternalServerError)
        }
    }
    routing {
        get("/healthz") {
            val ok = service.store.ping()
            call.respondText(
                if (ok) "ok" else "database unavailable",
                ContentType.Text.Plain,
                if (ok) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable,
            )
        }
        route("/v1") {
            installRoutes(service)
            boardRoutes(service)
            codeRoutes(service)
            adminRoutes(service)
        }
    }
}
