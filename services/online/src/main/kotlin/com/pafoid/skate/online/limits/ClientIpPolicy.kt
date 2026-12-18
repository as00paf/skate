package com.pafoid.skate.online.limits

/**
 * The client's IP for rate limits, bans and join codes. Behind Render's proxy the TCP peer is the proxy, which
 * appends the address it received the request from to [header] (`X-Forwarded-For`). The client controls everything
 * left of the entries the proxies appended, so this takes the [trustedHops]th entry from the right, never one the
 * client could write. [trustedHops] 0 (no proxy, a local run) uses the TCP peer.
 */
data class ClientIpPolicy(val header: String = "X-Forwarded-For", val trustedHops: Int = 1) {
    fun resolve(headerValue: String?, peer: String): String {
        if (trustedHops <= 0 || headerValue.isNullOrBlank()) return peer
        val entries = headerValue.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return entries.getOrNull(entries.size - trustedHops) ?: peer
    }
}
