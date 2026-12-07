package com.pafoid.skate.engine.net

val NET_TICK_RATE_RANGE = 10..240
val NET_INTERPOLATION_DELAY_RANGE_MS = 0..1000
val NET_MAX_PLAYERS_RANGE = 1..64
val NET_LAG_COMPENSATION_RANGE_MS = 0..1000
val NET_INPUT_REDUNDANCY_RANGE = 1..32
val NET_MAX_PREDICTION_RANGE_MS = 100..10_000
/** Unprivileged ports only, so a host never needs administrator rights. */
val NET_PORT_RANGE = 1024..65_535

/** Snapshot rates that [tickRate] accepts: its divisors, so snapshots fall on whole ticks. */
fun snapshotRateChoices(tickRate: Int): List<Int> = (1..tickRate).filter { tickRate % it == 0 }

/**
 * Edits that always give a valid [NetConfig]: each value is clamped to its range, and a tick rate change moves the
 * snapshot rate to the nearest divisor at or below it.
 */
fun NetConfig.withTickRate(rate: Int): NetConfig {
    val tick = rate.coerceIn(NET_TICK_RATE_RANGE)
    return copy(tickRate = tick, snapshotRate = snapshotRateAtMost(tick, snapshotRate))
}

fun NetConfig.withSnapshotRate(rate: Int): NetConfig = copy(snapshotRate = snapshotRateAtMost(tickRate, rate))

fun NetConfig.withInterpolationDelayMs(ms: Int): NetConfig = copy(interpolationDelayMs = ms.coerceIn(NET_INTERPOLATION_DELAY_RANGE_MS))

fun NetConfig.withMaxPlayers(players: Int): NetConfig = copy(maxPlayers = players.coerceIn(NET_MAX_PLAYERS_RANGE))

fun NetConfig.withLagCompensationMs(ms: Int): NetConfig = copy(lagCompensationMs = ms.coerceIn(NET_LAG_COMPENSATION_RANGE_MS))

fun NetConfig.withInputRedundancy(count: Int): NetConfig = copy(inputRedundancy = count.coerceIn(NET_INPUT_REDUNDANCY_RANGE))

fun NetConfig.withMaxPredictionMs(ms: Int): NetConfig = copy(maxPredictionMs = ms.coerceIn(NET_MAX_PREDICTION_RANGE_MS))

fun NetConfig.withPort(port: Int): NetConfig = copy(port = port.coerceIn(NET_PORT_RANGE))

private fun snapshotRateAtMost(tickRate: Int, rate: Int): Int =
    snapshotRateChoices(tickRate).lastOrNull { it <= rate } ?: 1
