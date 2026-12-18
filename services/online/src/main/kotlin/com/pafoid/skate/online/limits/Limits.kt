package com.pafoid.skate.online.limits

import com.pafoid.skate.online.Clock
import com.pafoid.skate.online.DAY_MS
import com.pafoid.skate.online.HOUR_MS
import com.pafoid.skate.online.MINUTE_MS

/** The abuse limits (docs/online-service.md, "Limits"). Per IP unless the name says install. */
data class LimitsConfig(
    val installs: Rate = Rate(5, HOUR_MS),
    val submits: Rate = Rate(30, MINUTE_MS),
    val names: Rate = Rate(10, HOUR_MS),
    val codeRegisters: Rate = Rate(10, HOUR_MS),
    val codeLookups: Rate = Rate(60, MINUTE_MS),
    /** Heartbeats (one every 30 s per host) and unpublish: room for a few hosts behind one router. */
    val codeHosting: Rate = Rate(30, MINUTE_MS),
    val reads: Rate = Rate(120, MINUTE_MS),
    val admin: Rate = Rate(60, MINUTE_MS),
    val submitsPerInstall: Rate = Rate(10, MINUTE_MS),
    val namesPerInstall: Rate = Rate(5, DAY_MS),
    /** Out-of-bounds scores an install may send in [DAY_MS] before its writes are refused for [lockMs]. */
    val maxViolationsPerDay: Int = 5,
    val lockMs: Long = DAY_MS,
)

/** One limiter per rule of [LimitsConfig]. */
class Limits(val config: LimitsConfig, clock: Clock) {
    val installs = RateLimiter(config.installs, clock)
    val submits = RateLimiter(config.submits, clock)
    val names = RateLimiter(config.names, clock)
    val codeRegisters = RateLimiter(config.codeRegisters, clock)
    val codeLookups = RateLimiter(config.codeLookups, clock)
    val codeHosting = RateLimiter(config.codeHosting, clock)
    val reads = RateLimiter(config.reads, clock)
    val admin = RateLimiter(config.admin, clock)
    val submitsPerInstall = RateLimiter(config.submitsPerInstall, clock)
    val namesPerInstall = RateLimiter(config.namesPerInstall, clock)
    val violations = ViolationTracker(config.maxViolationsPerDay, config.lockMs, clock)
}

/**
 * Counts out-of-bounds scores per install. The [maxPerDay]th one within a day locks the install's writes for [lockMs].
 * In memory: a restart forgets the counts, which only gives a cheater a few more refused scores.
 */
class ViolationTracker(private val maxPerDay: Int, private val lockMs: Long, private val clock: Clock) {
    private val recent = HashMap<String, ArrayDeque<Long>>()
    private val lockedUntil = HashMap<String, Long>()

    @Synchronized
    fun record(key: String) {
        val now = clock.millis()
        val times = recent.getOrPut(key) { ArrayDeque() }
        times.addLast(now)
        while (times.isNotEmpty() && times.first() <= now - DAY_MS) times.removeFirst()
        if (times.size >= maxPerDay) {
            lockedUntil[key] = now + lockMs
            recent.remove(key)
        }
    }

    /** Seconds until [key] may write again, 0 when it is not locked. */
    @Synchronized
    fun lockedForS(key: String): Long {
        val left = (lockedUntil[key] ?: 0L) - clock.millis()
        if (left <= 0) lockedUntil.remove(key)
        return if (left <= 0) 0 else (left + MS_PER_S - 1) / MS_PER_S
    }

    private companion object {
        const val MS_PER_S = 1000L
    }
}
