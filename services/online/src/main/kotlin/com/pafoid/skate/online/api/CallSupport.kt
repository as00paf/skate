package com.pafoid.skate.online.api

import com.pafoid.skate.online.OnlineService
import com.pafoid.skate.online.limits.RateLimiter
import com.pafoid.skate.online.store.Install
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Request bodies are small JSON objects: anything larger is refused before it is read. */
const val MAX_BODY_BYTES = 4096

val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private val ID = Regex("[A-Za-z0-9._-]{1,64}")

/** The caller's IP as [OnlineService.clientIp] reads it. */
fun ApplicationCall.clientIp(service: OnlineService): String =
    service.clientIp.resolve(request.headers[service.clientIp.header], request.local.remoteAddress)

/** Refuses a banned IP, then takes a token from [limiter]. Returns the caller's IP. */
fun ApplicationCall.admit(service: OnlineService, limiter: RateLimiter): String {
    val ip = clientIp(service)
    if (service.isIpBanned(ip)) forbidden("This address is banned.")
    val wait = limiter.acquire(ip)
    if (wait > 0) tooMany(wait)
    return ip
}

/** The install whose token is in `Authorization: Bearer`, or null when there is none. Refuses a token no one has. */
fun ApplicationCall.optionalInstall(service: OnlineService): Install? {
    val header = request.headers[HttpHeaders.Authorization] ?: return null
    val token = header.removePrefix("Bearer ").trim().takeIf { header.startsWith("Bearer ") && it.isNotEmpty() }
        ?: unauthorized("Send the install token as Authorization: Bearer <token>.")
    return service.store.installByTokenHash(OnlineService.tokenHash(token)) ?: unauthorized("Unknown install token.")
}

/** The calling install, which must belong to [gameId] (when given) and not be banned. */
fun ApplicationCall.requireInstall(service: OnlineService, gameId: String? = null): Install {
    val install = optionalInstall(service) ?: unauthorized("This route needs an install token.")
    if (install.banned) forbidden("This install is banned.")
    if (gameId != null && install.gameId != gameId) forbidden("This install belongs to another game.")
    return install
}

/** A path id (game, board): letters, digits and `. _ -`, at most 64. */
fun ApplicationCall.pathId(name: String): String {
    val value = parameters[name].orEmpty()
    if (!ID.matches(value)) badRequest("Invalid $name.")
    return value
}

fun isValidId(value: String) = ID.matches(value)

suspend fun <T> ApplicationCall.receiveJson(serializer: KSerializer<T>): T {
    val length = request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
    if (length != null && length > MAX_BODY_BYTES) throw HttpError(HttpStatusCode.PayloadTooLarge, "Body too large.")
    val text = receiveText()
    if (text.length > MAX_BODY_BYTES) throw HttpError(HttpStatusCode.PayloadTooLarge, "Body too large.")
    return try {
        json.decodeFromString(serializer, text)
    } catch (e: SerializationException) {
        badRequest("Invalid JSON body: ${e.message?.lineSequence()?.firstOrNull()}")
    } catch (e: IllegalArgumentException) {
        badRequest("Invalid JSON body: ${e.message?.lineSequence()?.firstOrNull()}")
    }
}

suspend fun <T> ApplicationCall.respondJson(
    serializer: KSerializer<T>,
    value: T,
    status: HttpStatusCode = HttpStatusCode.OK,
) = respondText(json.encodeToString(serializer, value), ContentType.Application.Json, status)
