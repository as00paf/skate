package com.pafoid.skate.engine.gameplay.ground

import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.max

/** Keeps a walker's feet on a [StepPath] up or down steps, and ends with them at rest on the ground after it. */
class StepClimb {

    var active = false
        private set

    /** How much the step it goes up is higher than the ground before it (m); 0 on the way down and without a climb. */
    var height = 0f
        private set

    /** Height still to rise to the top of the steps seen, as of the last physics step (m); below 0 on the way down. */
    val remaining: Float get() = if (active) (path?.end(way) ?: rest) - feet.y else 0f

    private var path: StepPath? = null
    private var way = 1f
    private var at = 0f
    private var missed = 0
    private var rested = 0
    private val feet = Vector3f()
    private var rest = 0f

    /** The speed it falls at off a low step (m/s), below 0; NaN on a path and at rest. */
    private var fall = Float.NaN
    val falling: Boolean get() = !fall.isNaN()

    /** The vertical speed last asked for, in m/s. */
    var asked = 0f
        private set

    /**
     * The [feet] move along [path] at [speed] from its start: up it, or down with [descending]. False when that is
     * level with the [ground], and no climb.
     */
    fun follow(feet: Vector3f, ground: Float, path: StepPath, speed: Float, descending: Boolean): Boolean {
        val direction = if (descending) -1f else 1f
        val level = listOf(0f, direction * speed * STEP).all { abs(path.height(it) - ground) <= FLAT }
        if (level) return false
        this.feet.set(feet)
        this.path = path
        at = 0f
        missed = 0
        rested = 0
        way = direction
        height = if (descending) 0f else path.rise
        fall = Float.NaN
        active = true
        return true
    }

    /** Off a low step it falls at [speed], as gravity has it, and is still walking. */
    fun fall(feet: Vector3f, ground: Float, speed: Float) {
        cancel()
        this.feet.set(feet)
        rest = ground
        fall = speed.coerceAtMost(0f)
        active = true
    }

    /** It falls, but a slope under its round end keeps the [feet] as far over the [ground] as they were. */
    fun held(feet: Vector3f, ground: Float): Boolean {
        val sunk = (this.feet.y - rest) - (feet.y - ground)
        return falling && asked < 0f && sunk < -asked * STEP * HELD
    }

    /** Stays on the last path while its steps are not seen for a moment: a ray can miss an edge it grazes. */
    fun coast(feet: Vector3f, ground: Float): Boolean {
        val last = path ?: return false
        at += way * GroundMath.horizontalLength(feet.x - this.feet.x, feet.z - this.feet.z)
        this.feet.set(feet)
        missed++
        return missed <= MOST_MISSED && abs(last.height(at) - ground) > StepPath.CLEARANCE + FLAT
    }

    /**
     * Without steps left the feet ease onto the [ground] close below them until they are [standing] on it. Elsewhere
     * they rest for a moment, so nothing of their vertical speed remains.
     */
    fun finish(feet: Vector3f, ground: Float?, standing: Boolean) {
        if (!active) return
        val near = ground?.takeIf { abs(feet.y - it) <= LANDING }
        val done = if (near != null) standing && abs(feet.y - near) < SETTLED else asked == 0f || rested >= MOST_MISSED
        if (done || falling) return cancel()
        this.feet.set(feet)
        rest = near?.let { (feet.y + it) / 2f } ?: feet.y
        rested = if (near == null) rested + 1 else 0
        path = null
        height = 0f
    }

    /** Something underfoot knocked the walker up at [speed]: [finish] takes it back to the ground. */
    fun catchBump(speed: Float) {
        active = true
        asked = speed
    }

    /** Vertical speed (m/s) that keeps the feet on the way at [speed] along it, at most [maxSpeed] off a slope. */
    fun velocity(speed: Float, dt: Float, maxSpeed: Float): Float {
        val time = dt.coerceAtLeast(STEP)
        val target = path?.height(at + way * speed * time) ?: rest
        if (falling) return max(fall, (rest - feet.y) / time)
        val fastest = max(maxSpeed, speed * STEEPEST)
        return ((target - feet.y) / time).coerceIn(-fastest, fastest)
    }

    /** The [velocity] to give the body now. */
    fun ask(speed: Float, dt: Float, maxSpeed: Float): Float = velocity(speed, dt, maxSpeed).also { asked = it }

    fun cancel() {
        active = false
        path = null
        height = 0f
        asked = 0f
        rested = 0
        fall = Float.NaN
    }

    private companion object {
        /** A frame can be shorter than the physics step its velocity is held for. */
        const val STEP = 1f / 60f
        const val FLAT = 0.002f
        const val LANDING = 0.05f
        const val SETTLED = 0.004f

        /** Of the way it asked to fall in a physics step. */
        const val HELD = 0.25f

        /** Physics steps; a slow frame holds two. */
        const val MOST_MISSED = 2

        /** Rise over run of the steepest stair followed at any speed. */
        const val STEEPEST = 1.2f
    }
}
