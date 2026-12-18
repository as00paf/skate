package com.pafoid.skate.online

import com.pafoid.skate.online.codes.JoinCodeRegistry
import com.pafoid.skate.online.limits.ClientIpPolicy
import com.pafoid.skate.online.limits.Limits
import com.pafoid.skate.online.limits.LimitsConfig
import com.pafoid.skate.online.limits.NameRules
import com.pafoid.skate.online.store.Store
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * Everything the routes share: the store, the clock, the limits, the join codes and the admin token. [adminToken]
 * null (or shorter than [MIN_ADMIN_TOKEN]) turns the admin routes off.
 */
class OnlineService(
    val store: Store,
    val clock: Clock = Clock.SYSTEM,
    limitsConfig: LimitsConfig = LimitsConfig(),
    adminToken: String? = null,
    val clientIp: ClientIpPolicy = ClientIpPolicy(),
    val names: NameRules = NameRules.fromResource(),
) {
    private val random = SecureRandom()
    val limits = Limits(limitsConfig, clock)
    val codes = JoinCodeRegistry(clock, random)
    private val adminHash: ByteArray? = adminToken?.trim()?.takeIf { it.length >= MIN_ADMIN_TOKEN }?.let(::sha256)
    val adminEnabled get() = adminHash != null

    /** Cached: every request checks it. Written through by the ban route. */
    private val bannedIps: MutableSet<String> = ConcurrentHashMap.newKeySet<String>().apply { addAll(store.ipBans()) }

    fun isIpBanned(ip: String) = ip in bannedIps

    fun setIpBanned(ip: String, banned: Boolean) {
        store.setIpBanned(ip, banned, clock.millis())
        if (banned) bannedIps += ip else bannedIps -= ip
    }

    /** Constant time, so the response time does not leak how much of a guess was right. */
    fun isAdmin(token: String): Boolean = adminHash?.let { MessageDigest.isEqual(it, sha256(token)) } ?: false

    /** 32 random bytes, URL-safe base64: the install's bearer token. Only its hash is stored. */
    fun newToken(): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(TOKEN_BYTES).also(random::nextBytes))

    companion object {
        const val MIN_ADMIN_TOKEN = 24
        private const val TOKEN_BYTES = 32

        fun sha256(text: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())

        fun tokenHash(token: String): String = sha256(token).joinToString("") { "%02x".format(it) }
    }
}
