package com.pafoid.skate.engine.gameplay.traversal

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
        c.plan?.let { return out.set(it.landing).add(0f, t.eyeHeight - t.dropAhead, 0f) }
        c.hold?.let { return it.point(out) }
        c.barHold?.let { return out.set(it.hands).fma(t.distance / 2f, it.along) }
        c.climbHold?.let { return out.set(it.feet).add(0f, c.climbTuning.handHeight + t.climbLookUp, 0f).fma(-c.climbTuning.wallGap, it.normal) }
        val reading = c.lastReading
        if (!c.active && reading.move != TraversalMove.NONE && reading.edge.distance(feet) <= t.distance) return out.set(reading.edge)
        return out.set(feet).fma(t.distance, forward).add(0f, t.eyeHeight - t.dropAhead, 0f)
    }
}
