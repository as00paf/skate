package com.pafoid.skate.engine.gameplay.vehicle

import com.pafoid.skate.engine.ecs.GameObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Where across the road one driver goes, and how fast behind the others. The one behind is responsible: it follows or
 * passes, and nobody steers across a vehicle beside it.
 */
internal class VehicleTraffic {
    /** Metres to the left of the line the driver steers along. */
    var side = 0f
        private set

    /** Where [side] goes to. */
    var wantedSide = 0f
        private set

    /** Speed in m/s the vehicle ahead allows; infinite without one. */
    var allowedSpeed = Float.POSITIVE_INFINITY
        private set

    var passing: GameObject? = null
        private set

    /** Seconds the vehicle ahead has held this one back, running down again while it does not. */
    private var heldBack = 0f

    val following: Boolean get() = heldBack > FOLLOWING_AFTER

    fun reset(side: Float = 0f) {
        this.side = side
        wantedSide = side
        allowedSpeed = Float.POSITIVE_INFINITY
        passing = null
        heldBack = 0f
    }

    fun update(me: RoadUser, others: List<RoadUser>, road: RoadAhead, dt: Float) {
        val near = nearby(me, others, road)
        if (passing != null && !stillPassing(me, near, road)) {
            passing = null
            heldBack = 0f
        }
        allowedSpeed = speedBehind(blocker(me, near), me, road)
        heldBack = (heldBack + if (allowedSpeed < road.freeSpeed) dt else -dt).coerceIn(0f, LONGEST_HELD)
        if (passing == null && startPass(me, near, road)) allowedSpeed = speedBehind(blocker(me, near), me, road)

        val inTheWay = near.filter { it.user.go === passing || SideChoice.blocks(it, me, road) }
        wantedSide = SideChoice.of(me, inTheWay, side, road)
        me.wantedSide = wantedSide
        val step = SIDE_SPEED * min(1f, abs(me.speed) / FULL_SIDE_SPEED_AT) * dt
        side += (wantedSide - side).coerceIn(-step, step)
    }

    private fun startPass(me: RoadUser, near: List<Near>, road: RoadAhead): Boolean {
        val rival = blocker(me, near)?.takeIf { maySlipPast(it, me, road) } ?: return false
        val inTheWay = near.filter { it.ahead || SideChoice.blocks(it, me, road) }
        if (SideChoice.free(me, inTheWay, road) != null) passing = rival.user.go
        return passing != null
    }

    /** False once the pass is over, or called off because a tight bend comes before it got alongside. */
    private fun stillPassing(me: RoadUser, near: List<Near>, road: RoadAhead): Boolean {
        val rival = near.firstOrNull { it.user.go === passing } ?: return false
        return if (rival.ahead) rival.beside || rival.gap < PASS_RANGE && !road.noPassing else rival.gap < me.halfLength
    }

    private fun nearby(me: RoadUser, others: List<RoadUser>, road: RoadAhead): List<Near> {
        val sight = me.speed * me.speed / (2f * road.braking) + SIGHT_MARGIN
        return others.filter { it !== me }
            .map { Near(it, road.line.between(me.place, it.place), 0f) }
            .map { Near(it.user, it.along, abs(it.along) - me.halfLength - it.user.halfLength) }
            .filter { if (it.ahead) it.gap < sight else it.gap < 2f * me.halfLength }
    }

    /** The nearest one ahead that is in this vehicle's lane, or between it and the lane it goes to. */
    private fun blocker(me: RoadUser, near: List<Near>): Near? = near.filter { it.ahead }.filter {
        val reach = me.halfWidth + it.user.halfWidth + TOUCH
        val own = abs(me.side - it.user.side) < reach || abs(side - it.user.side) < reach
        own || it.user.go !== passing && it.user.side in min(0f, side) - reach..max(0f, side) + reach
    }.minByOrNull { it.along }

    private fun speedBehind(blocker: Near?, me: RoadUser, road: RoadAhead): Float {
        if (blocker == null) return Float.POSITIVE_INFINITY
        val theirs = blocker.user.speed.coerceAtLeast(0f)
        val spare = blocker.gap - RoadAhead.STANDING_GAP - road.timeGap * me.speed.coerceAtLeast(0f)
        val room = (blocker.gap - RoadAhead.STANDING_GAP).coerceAtLeast(0f)
        val latest = sqrt(theirs * theirs + 2f * road.braking * room)
        return min(theirs + spare * CLOSING_RATE, latest).coerceAtLeast(0f)
    }

    private fun maySlipPast(blocker: Near, me: RoadUser, road: RoadAhead): Boolean {
        val pace = blocker.user.pace
        val slower = pace == null || (me.pace ?: 0f) > pace
        return slower && !road.noPassing && heldBack > PATIENCE && blocker.gap < PASS_RANGE
    }

    private companion object {
        /** Metres between two vehicles under which they count as in one lane. */
        const val TOUCH = 0.2f
        const val SIGHT_MARGIN = 20f
        const val PASS_RANGE = 30f

        /** Seconds held back before a pass. */
        const val PATIENCE = 0.7f
        const val FOLLOWING_AFTER = 0.3f
        const val LONGEST_HELD = 1f

        /** Share of the spare gap closed per second. */
        const val CLOSING_RATE = 0.5f

        /** Metres per second across the road, reached at [FULL_SIDE_SPEED_AT] m/s. */
        const val SIDE_SPEED = 3f
        const val FULL_SIDE_SPEED_AT = 8f
    }
}
