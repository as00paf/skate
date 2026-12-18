package com.pafoid.skate.online.codes

import com.pafoid.skate.online.Clock
import java.security.SecureRandom
import java.util.Random
import java.util.UUID

/** Where a host listens: [publicAddress] is the address the service saw it come from. */
data class HostAddress(val publicAddress: String, val port: Int, val protocol: Int, val lanAddresses: List<String>)

/** A host registered under a join code. */
data class HostEntry(
    val gameId: String,
    val code: String,
    val installId: UUID,
    val host: HostAddress,
    val expiresAtMs: Long,
)

enum class HostCheck { OK, NOT_FOUND, FORBIDDEN }

/**
 * Live join codes, in memory: they last [ttlMs] after the host's last heartbeat, and after a restart the host's next
 * heartbeat (a 404) registers the same code again. Codes are per game; an install holds at most one live code per
 * game, so registering again replaces its previous one. Codes are 6 characters of Crockford base32
 * (the engine's `JoinCode`).
 */
class JoinCodeRegistry(
    private val clock: Clock,
    private val random: Random = SecureRandom(),
    val ttlMs: Long = 90_000,
    private val maxCodes: Int = 20_000,
) {
    private val entries = HashMap<Pair<String, String>, HostEntry>()
    private var nextSweepMs = 0L

    /**
     * Registers a host. [wanted] is the code it had before (given back when free or already its own). Null when the
     * registry is full.
     */
    @Synchronized
    fun register(gameId: String, installId: UUID, host: HostAddress, wanted: String?): HostEntry? {
        val now = sweep()
        val asked = wanted?.let(::normalize)?.takeIf { code ->
            live(gameId, code, now).let { it == null || it.installId == installId }
        }
        entries.values.removeAll { it.gameId == gameId && it.installId == installId && it.code != asked }
        val code = asked ?: freshCode(gameId).takeIf { entries.size < maxCodes }
        val entry = code?.let { HostEntry(gameId, it, installId, host, now + ttlMs) }
        entry?.let { entries[gameId to it.code] = it }
        return entry
    }

    /** Keeps the code alive for another [ttlMs]. */
    @Synchronized
    fun heartbeat(gameId: String, code: String, installId: UUID): HostCheck {
        val now = sweep()
        val check = check(gameId, code, installId, now)
        if (check == HostCheck.OK) {
            entries.computeIfPresent(gameId to code) { _, e -> e.copy(expiresAtMs = now + ttlMs) }
        }
        return check
    }

    @Synchronized
    fun remove(gameId: String, code: String, installId: UUID): HostCheck {
        val check = check(gameId, code, installId, sweep())
        if (check == HostCheck.OK) entries.remove(gameId to code)
        return check
    }

    @Synchronized
    fun lookup(gameId: String, code: String): HostEntry? = live(gameId, code, sweep())

    @Synchronized
    fun size(): Int {
        val now = sweep()
        return entries.values.count { it.expiresAtMs > now }
    }

    private fun live(gameId: String, code: String, now: Long): HostEntry? =
        entries[gameId to code]?.takeIf { it.expiresAtMs > now }

    private fun check(gameId: String, code: String, installId: UUID, now: Long): HostCheck {
        val entry = live(gameId, code, now) ?: return HostCheck.NOT_FOUND
        return if (entry.installId == installId) HostCheck.OK else HostCheck.FORBIDDEN
    }

    private fun freshCode(gameId: String): String? = generateSequence {
        String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
    }.take(ATTEMPTS).firstOrNull { (gameId to it) !in entries }

    /** Drops expired codes, at most once a second (reads check the expiry themselves); returns the time. */
    private fun sweep(): Long {
        val now = clock.millis()
        if (now >= nextSweepMs) {
            entries.values.removeAll { it.expiresAtMs <= now }
            nextSweepMs = now + SWEEP_MS
        }
        return now
    }

    companion object {
        const val LENGTH = 6
        const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        private const val ATTEMPTS = 20
        private const val SWEEP_MS = 1000L

        /**
         * What the player typed, as stored: case, spaces and dashes ignored, `O` read as `0`, `I` and `L` as `1`
         * (Crockford's decoding, the same as the engine's `JoinCode.normalize`). Null when it is not a code.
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
}
