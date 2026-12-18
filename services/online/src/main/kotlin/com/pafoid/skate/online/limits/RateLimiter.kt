package com.pafoid.skate.online.limits

import com.pafoid.skate.online.Clock
import kotlin.math.ceil

/** At most [count] actions per [periodMs], refilled continuously. */
data class Rate(val count: Int, val periodMs: Long)

/**
 * Token buckets keyed by IP or install id, in memory (the service runs one instance). A key starts with a full
 * bucket of [Rate.count] tokens; each action takes one, and tokens come back at `count / period`.
 */
class RateLimiter(private val rate: Rate, private val clock: Clock, private val maxKeys: Int = 50_000) {
    private class Bucket(var tokens: Double, var atMs: Long)

    private val buckets = HashMap<String, Bucket>()
    private val perMs = rate.count.toDouble() / rate.periodMs

    /** Takes a token for [key]: 0 when allowed, otherwise the seconds to wait (at least 1) for the next token. */
    @Synchronized
    fun acquire(key: String): Long {
        val now = clock.millis()
        if (buckets.size >= maxKeys) prune(now)
        val bucket = buckets.getOrPut(key) { Bucket(rate.count.toDouble(), now) }
        refill(bucket, now)
        if (bucket.tokens >= 1.0) {
            bucket.tokens -= 1.0
            return 0
        }
        return maxOf(1L, ceil((1.0 - bucket.tokens) / perMs / MS_PER_S).toLong())
    }

    private fun refill(bucket: Bucket, now: Long) {
        bucket.tokens = minOf(rate.count.toDouble(), bucket.tokens + (now - bucket.atMs) * perMs)
        bucket.atMs = now
    }

    /** Drops full buckets: a key that comes back starts full anyway. */
    private fun prune(now: Long) {
        buckets.values.forEach { refill(it, now) }
        buckets.values.removeAll { it.tokens >= rate.count }
    }

    private companion object {
        const val MS_PER_S = 1000.0
    }
}
