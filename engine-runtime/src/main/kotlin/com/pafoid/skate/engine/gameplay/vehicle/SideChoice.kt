package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.GameObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/** One vehicle on a [DrivingLine]: [place] metres along it and [side] metres to its left. */
internal class RoadUser(
    val go: GameObject,
    val place: Float,
    val side: Float,
    /** Speed along the line, in m/s. */
    val speed: Float,
    val halfLength: Float,
    val halfWidth: Float,
) {
    /** Where its driver means to go. */
    var wantedSide = side

    /** The skill of a driver that is racing; null for everything else, which may be slower or faster at any time. */
    var pace: Float? = null
}

/** The road and the driver's own limits for one step. */
internal class RoadAhead(
    val line: DrivingLine,
    val halfWidth: Float,
    /** Speed the bends allow, in m/s. */
    val freeSpeed: Float,
    val driver: DriverLimits,
    /** Too close to a tight bend to start a pass. */
    val noPassing: Boolean,
) {
    val braking: Float get() = driver.braking
    val timeGap: Float get() = driver.timeGap

    companion object {
        /** Metres between bumpers at a standstill. */
        const val STANDING_GAP = 2f
    }
}

/** Another vehicle as one driver sees it: [along] metres ahead, with [gap] metres between the bumpers. */
internal class Near(val user: RoadUser, val along: Float, val gap: Float) {
    val beside: Boolean get() = gap < BESIDE
    val ahead: Boolean get() = along > 0f
    val low: Float get() = min(user.side, user.wantedSide)
    val high: Float get() = max(user.side, user.wantedSide)

    private companion object {
        const val BESIDE = 1f
    }
}

/** Where across the road a driver has room. */
internal object SideChoice {
    /** Metres between two vehicles side by side. */
    private const val CLEARANCE = 0.8f
    private const val ROUNDING = 0.01f

    /** Whether the driver has to keep clear of [other] sideways: beside it, or close and already clear of its lane. */
    fun blocks(other: Near, me: RoadUser, road: RoadAhead): Boolean {
        val clear = abs(me.side - other.user.side) >= me.halfWidth + other.user.halfWidth
        val close = !other.ahead || other.gap < RoadAhead.STANDING_GAP + road.timeGap * me.speed
        return other.beside || clear && close
    }

    /** The free place nearest the line; without one, as far from the vehicle beside as the road goes, or [side]. */
    fun of(me: RoadUser, inTheWay: List<Near>, side: Float, road: RoadAhead): Float {
        val edge = edge(me, road)
        val beside = inTheWay.filter { it.beside }.minByOrNull { abs(it.user.side - me.side) }
        return free(me, inTheWay, road) ?: beside?.let {
            val room = me.halfWidth + it.user.halfWidth + CLEARANCE
            (it.user.side + if (me.side < it.user.side) -room else room).coerceIn(-edge, edge)
        } ?: side.coerceIn(-edge, edge)
    }

    /** The place nearest the line that is clear of all of [inTheWay]; null without room. */
    fun free(me: RoadUser, inTheWay: List<Near>, road: RoadAhead): Float? {
        val edge = edge(me, road)
        val places = listOf(0f) + inTheWay.flatMap {
            val room = me.halfWidth + it.user.halfWidth + CLEARANCE
            listOf(it.low - room, it.high + room)
        }
        return places.filter { abs(it) <= edge && inTheWay.all { other -> clears(it, me, other) } }
            .minByOrNull { abs(it) + abs(it - me.side) }
    }

    private fun edge(me: RoadUser, road: RoadAhead): Float = (road.halfWidth - me.halfWidth).coerceAtLeast(0f)

    private fun clears(place: Float, me: RoadUser, other: Near): Boolean {
        val room = me.halfWidth + other.user.halfWidth + CLEARANCE - ROUNDING
        val crosses = other.beside && sign(place - other.user.side) != sign(me.side - other.user.side)
        return !crosses && (place <= other.low - room || place >= other.high + room)
    }
}
