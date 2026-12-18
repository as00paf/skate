package com.pafoid.skate.online.api

import io.ktor.http.HttpStatusCode

/** Ends a request with [status] and `{"error": message}`; [retryAfterS] becomes the `Retry-After` header of a 429. */
class HttpError(val status: HttpStatusCode, override val message: String, val retryAfterS: Long? = null) :
    RuntimeException(message)

fun badRequest(message: String): Nothing = throw HttpError(HttpStatusCode.BadRequest, message)

fun notFound(message: String): Nothing = throw HttpError(HttpStatusCode.NotFound, message)

fun forbidden(message: String): Nothing = throw HttpError(HttpStatusCode.Forbidden, message)

fun unauthorized(message: String): Nothing = throw HttpError(HttpStatusCode.Unauthorized, message)

fun tooMany(retryAfterS: Long): Nothing =
    throw HttpError(HttpStatusCode.TooManyRequests, "Too many requests. Try again in $retryAfterS s.", retryAfterS)
