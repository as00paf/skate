package com.pafoid.skate.engine.gameplay.swim

import com.pafoid.skate.engine.ecs.components.SwimComponent
import kotlin.math.abs

/** `breathSeconds` = 0 is unlimited. */
object SwimBreath {

    const val STEP = 0.01f

    /** Returns the share left. */
    fun step(c: SwimComponent, headUnder: Boolean, dt: Float): Float {
        if (c.breathSeconds <= 0f) {
            c.breath = Float.NaN
            return 1f
        }
        val left = if (c.breath.isNaN()) c.breathSeconds else c.breath.coerceIn(0f, c.breathSeconds)
        val next = if (headUnder) left - dt else left + c.breathRefillRate * dt
        c.breath = next.coerceIn(0f, c.breathSeconds)
        return c.breathFraction
    }

    fun refill(c: SwimComponent) {
        c.breath = Float.NaN
    }

    /** [last] NaN counts as full. Published by [STEP] or more, across [warning] either way, or reaching empty or full. */
    fun publishes(last: Float, now: Float, warning: Float): Boolean {
        val from = if (last.isNaN()) 1f else last
        if (now == from) return false
        if (abs(now - from) >= STEP - 1e-6f) return true
        if ((from < warning) != (now < warning)) return true
        return now <= 0f || now >= 1f
    }

    fun warns(c: SwimComponent, fraction: Float = c.breathFraction): Boolean = fraction < c.breathWarning
}
