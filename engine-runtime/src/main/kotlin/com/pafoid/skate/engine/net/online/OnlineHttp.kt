package com.pafoid.skate.engine.net.online

/**
 * One JSON request to the Skate online service. [path] is relative to `/v1`, for
 * example `/games/crashbang/codes`. [bearer] is the install token for routes that need one.
 */
data class OnlineRequest(val method: String, val path: String, val body: String? = null, val bearer: String? = null)

/** [retryAfterS] is the `Retry-After` header of a 429. */
data class OnlineResponse(val status: Int, val body: String = "", val retryAfterS: Int? = null)

/**
 * The HTTP seam of the online service clients. The real one adds the base URL, timeouts long enough for a
 * service waking from sleep, and retries; tests use an in-process fake. Throws
 * [java.io.IOException] on a network failure or timeout.
 */
fun interface OnlineHttp {
    suspend fun send(request: OnlineRequest): OnlineResponse
}
