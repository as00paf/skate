package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import kotlinx.serialization.Serializable
import org.joml.Vector3f

/** Metres. */
@Serializable
data class HeadLookTuning(
    /** The head turns toward what the character is about to use. */
    var enabled: Boolean = true,
    /** Obstacles farther than this are not looked at; with none, it looks this far ahead. */
    @field:Range(min = 0.5) var distance: Float = 5f,
    @field:Range(min = 0.0) var eyeHeight: Float = 1.6f,
    /** How far below eye level the point ahead is: the eyes follow the ground a few strides on. */
    @field:Range(min = 0.0) var dropAhead: Float = 0.6f,
    /** Above the hands, when climbing: the eyes follow the way up. */
    @field:Range(min = 0.0) var climbLookUp: Float = 0.6f,
)

/** Where the `look` IK goal goes: the move's target while one plays, else the obstacle ahead, else the way ahead. */
object TraversalLook {

    fun target(feet: Vector3f, forward: Vector3f, c: TraversalComponent, out: Vector3f = Vector3f()): Vector3f {
        val t = c.headLook
        val plan = c.plan
        val hold = c.hold
        val bar = c.barHold
        val climb = c.climbHold
        val reading = c.lastReading
        fun before(point: Vector3f) = Vector3f(point).sub(feet).dot(forward) > PASSED
        return when {
            plan != null && before(plan.landing) -> out.set(plan.landing).add(0f, t.eyeHeight - t.dropAhead, 0f)
            hold != null -> hold.point(out)
            bar != null -> out.set(bar.hands).fma(t.distance / 2f, bar.along)
            climb != null -> out.set(climb.feet).add(0f, climbLook(c, climb), 0f)
                .fma(-c.climbTuning.wallGap, climb.normal)
            !c.active && reading.move != TraversalMove.NONE && reading.edge.distance(feet) <= t.distance &&
                before(reading.edge) ->
                out.set(reading.edge)
            else -> out.set(feet).fma(t.distance, forward).add(0f, t.eyeHeight - t.dropAhead, 0f)
        }
    }

    /** Metres ahead of his feet. What is closer is as good as passed: he would look down, then back at it. */
    private const val PASSED = 1f

    /** Over the feet: up the climb, or down past the feet in a slide. */
    private fun climbLook(c: TraversalComponent, climb: ClimbHold): Float {
        val up = c.climbTuning.handHeight + c.headLook.climbLookUp
        return up * (1f - MotionWarp.ease(climb.pole?.slide ?: 0f))
    }
}
