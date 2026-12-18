package com.pafoid.skate.online

/** Wall clock in milliseconds; tests use a fake one to step through rate limits and code expiry. */
fun interface Clock {
    fun millis(): Long

    companion object {
        val SYSTEM = Clock { System.currentTimeMillis() }
    }
}

const val MINUTE_MS = 60_000L
const val HOUR_MS = 60 * MINUTE_MS
const val DAY_MS = 24 * HOUR_MS
