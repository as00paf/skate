package com.pafoid.skate.engine.net

import java.net.InetAddress

/**
 * Join codes (docs/online-join-codes.md): a host publishes a short code, players type it to join. [JoinCodeResolver]
 * is the seam the session uses; `engine/net/online/ServiceJoinCodeResolver` implements it over the Skate online
 * service, a Steam lobby resolver can implement it too.
 */
interface JoinCodeResolver {
    /** Registers a hosted game and returns its code. [JoinCodeRequest.preferredCode] asks for an expired code back. */
    suspend fun publish(request: JoinCodeRequest): JoinCodeResult<PublishedJoinCode>

    /** Keeps [code] alive. [JoinCodeFailure.NOT_FOUND] means it expired: publish again. */
    suspend fun heartbeat(code: String): JoinCodeResult<Unit>

    suspend fun unpublish(code: String): JoinCodeResult<Unit>

    /** Looks [code] up and returns where to connect, best address first. */
    suspend fun resolve(code: String): JoinCodeResult<ResolvedJoinCode>
}

data class JoinCodeRequest(
    val port: Int,
    val protocol: Int,
    val lanAddresses: List<String>,
    val preferredCode: String? = null,
)

data class PublishedJoinCode(val code: String, val publicAddress: String?, val ttlS: Int)

/** [candidates] are in the order to try them; every one uses the host's [port]. */
data class ResolvedJoinCode(val code: String, val protocol: Int, val port: Int, val candidates: List<HostEndpoint>)

enum class JoinCodeFailure {
    /** The text is not a join code (checked before any request). */
    INVALID,

    /** No game has that code, or it expired. */
    NOT_FOUND,

    /** The service refused the caller (an unknown install token, another install's code, a ban). */
    REFUSED,

    /** Too many requests from this address: wait [JoinCodeResult.Failed.retryAfterS]. */
    RATE_LIMITED,

    /** The service did not answer, answered 5xx, sent something unreadable, or gave no install token yet. */
    UNAVAILABLE,
}

sealed interface JoinCodeResult<out T> {
    data class Ok<T>(val value: T) : JoinCodeResult<T>

    data class Failed(
        val kind: JoinCodeFailure,
        val reason: String,
        val retryAfterS: Int? = null,
    ) : JoinCodeResult<Nothing>
}

/** A host address and UDP port. [toString] gives `1.2.3.4:27015` or `[2001:db8::5]:27015`. */
data class HostEndpoint(val host: String, val port: Int) {
    init {
        require(host.isNotBlank()) { "host is blank" }
        require(port in 1..65_535) { "port must be 1..65535" }
    }

    override fun toString(): String = if (':' in host) "[$host]:$port" else "$host:$port"

    companion object {
        /**
         * Parses `203.0.113.5`, `203.0.113.5:27016`, `2001:db8::5`, `[2001:db8::5]` or `[2001:db8::5]:27016`.
         * Without a port, [defaultPort] (NetConfig.port). Returns null for anything else.
         */
        fun parse(address: String, defaultPort: Int): HostEndpoint? {
            val text = address.trim()
            val (host, port) =
                if (text.startsWith("[")) splitBracketed(text, defaultPort) else splitPlain(text, defaultPort)
            val valid = host.isNotEmpty() && host.none { it.isWhitespace() || it in "[]" } && (port ?: 0) in 1..65_535
            return if (valid && port != null) HostEndpoint(host, port) else null
        }

        private fun splitBracketed(text: String, defaultPort: Int): Pair<String, Int?> {
            val close = text.indexOf(']')
            val host = if (close >= 2) text.substring(1, close) else ""
            val rest = text.substring(close + 1)
            val port = when {
                ':' !in host -> null
                rest.isEmpty() -> defaultPort
                rest.startsWith(":") -> rest.substring(1).toIntOrNull()
                else -> null
            }
            return host to port
        }

        /** One colon separates a port; more is a bare IPv6 address. */
        private fun splitPlain(text: String, defaultPort: Int): Pair<String, Int?> = when (text.count { it == ':' }) {
            1 -> text.substringBefore(':') to text.substringAfter(':').toIntOrNull()
            else -> text to defaultPort
        }
    }
}

/** Join code text: 6 characters of Crockford base32, as the online service hands them out. */
object JoinCode {
    const val LENGTH = 6
    const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    /**
     * What the player typed, as the service stores it: case, spaces and dashes ignored, `O` read as `0`, `I` and `L`
     * as `1` (Crockford's decoding). Null when it is not a code.
     */
    fun normalize(typed: String): String? {
        val sb = StringBuilder(LENGTH)
        for (c in typed) {
            when (val u = c.uppercaseChar()) {
                ' ', '-', '\t' -> Unit
                'O' -> sb.append('0')
                'I', 'L' -> sb.append('1')
                else -> if (u in ALPHABET) sb.append(u) else return null
            }
        }
        return sb.toString().takeIf { it.length == LENGTH }
    }
}

/** Player-facing failure texts of joining. */
object JoinMessages {
    /** The joiner reached no address of the host, almost always a port the host did not forward. */
    fun unreachableHost(port: Int): String =
        "Could not reach the host. The host must forward UDP port $port to their computer."

    fun invalidCode(typed: String): String = "\"${typed.trim()}\" is not a join code (6 letters and digits)."

    fun codeNotFound(code: String): String = "No game has the code $code. It may have ended."

    const val HOST_LEFT = "The host left the game."

    const val CONNECTION_LOST = "The connection to the host was lost."

    /** A Steam lobby was joined but its host did not answer over Steam's network. */
    const val PLATFORM_HOST_UNREACHABLE = "Could not reach the host over Steam."

    fun protocolMismatch(host: Int, local: Int): String =
        "The host runs another version of the game (protocol $host, this game $local)."
}

/**
 * Orders where to reach a host that registered [publicAddress] and [lanAddresses]. When the joiner's
 * public address ([yourAddress]) equals the host's, both are behind the same router: its LAN addresses come first,
 * because many home routers do not loop a public address back inside. Otherwise only the public address is tried: a
 * private address from another network could reach an unrelated machine on the joiner's own network.
 */
fun joinCandidates(
    publicAddress: String,
    lanAddresses: List<String>,
    yourAddress: String?,
    port: Int,
): List<HostEndpoint> {
    val public = HostEndpoint(publicAddress.trim(), port)
    if (yourAddress == null || !sameAddress(yourAddress, publicAddress)) return listOf(public)
    val lan = lanAddresses.mapNotNull { HostEndpoint.parse(it, port)?.let { e -> HostEndpoint(e.host, port) } }
    return (lan + public).distinct()
}

private fun sameAddress(a: String, b: String): Boolean {
    val x = a.trim().removeSurrounding("[", "]")
    val y = b.trim().removeSurrounding("[", "]")
    val bothIpv6 = ':' in x && ':' in y
    return x.equals(y, ignoreCase = true) || (bothIpv6 && literalBytes(x)?.contentEquals(literalBytes(y)) == true)
}

private fun literalBytes(literal: String): ByteArray? =
    runCatching { InetAddress.getByName(literal).address }.getOrNull()

sealed interface JoinOutcome {
    data class Connected(val endpoint: HostEndpoint) : JoinOutcome

    data class Failed(val reason: String, val kind: JoinCodeFailure? = null) : JoinOutcome
}

/**
 * Joins by code: checks the text, resolves it, refuses another protocol before connecting, then calls [connect] on
 * each candidate in order (it returns true once the host answered, false on timeout). When no candidate answers, the
 * failure names the host's port ([JoinMessages.unreachableHost]).
 */
suspend fun joinByCode(
    resolver: JoinCodeResolver,
    typed: String,
    protocolVersion: Int,
    connect: suspend (HostEndpoint) -> Boolean,
): JoinOutcome {
    val code = JoinCode.normalize(typed)
        ?: return JoinOutcome.Failed(JoinMessages.invalidCode(typed), JoinCodeFailure.INVALID)
    return when (val r = resolver.resolve(code)) {
        is JoinCodeResult.Failed -> JoinOutcome.Failed(r.reason, r.kind)
        is JoinCodeResult.Ok ->
            if (r.value.protocol != protocolVersion) {
                JoinOutcome.Failed(JoinMessages.protocolMismatch(r.value.protocol, protocolVersion))
            } else {
                connectFirst(r.value.candidates, r.value.port, connect)
            }
    }
}

/**
 * Tries [candidates] in order; none answering gives [JoinMessages.unreachableHost] for [port]. Joins by address use
 * it too.
 */
suspend fun connectFirst(
    candidates: List<HostEndpoint>,
    port: Int,
    connect: suspend (HostEndpoint) -> Boolean,
): JoinOutcome {
    for (candidate in candidates) if (connect(candidate)) return JoinOutcome.Connected(candidate)
    return JoinOutcome.Failed(JoinMessages.unreachableHost(port))
}
