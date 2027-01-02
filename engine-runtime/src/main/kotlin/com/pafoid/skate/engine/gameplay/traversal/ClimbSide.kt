package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign

/**
 * This frame's way along a wall, in metres to the right and up, with the stick sideways: as fast as the sideways clip
 * goes, straight or slanting. Null when he does not go sideways, or the wall ends there.
 */
internal fun TraversalStep.climbAside(
    c: TraversalComponent, hold: ClimbHold, input: TraversalInput, dt: Float,
): Vector2f? {
    val threshold = c.ledgeTuning.stickThreshold
    val side = input.move.dot(hold.right)
    val goes = hold.kind == ClimbKind.WALL && abs(side) >= threshold
    if (!goes || !SideWall(hold, c.climbTuning, probeOf(input)).goesOn(sign(side))) return null
    val up = (-input.move.dot(hold.normal)).takeIf { abs(it) >= threshold } ?: 0f
    val pose = if (side > 0f) TraversalComponent.WALL_SIDE else TraversalComponent.WALL_SIDE_LEFT
    val clip = clipOf(c, pose, if (side > 0f) MoveClips.WALL_SIDE_RIGHT else MoveClips.WALL_SIDE_LEFT)
    if (c.pose != pose) c.time = 0f
    c.pose = pose
    val pace = abs(clip.sideTravel) / clip.duration
    val way = Vector2f(side, up).normalize(pace)
    hold.stray.set(hold.right).mul(way.x - sign(side) * pace).add(hold.up(way.y)).sub(hold.feet)
    return way.mul(dt)
}

/** He climbs along the wall, so the clip that shows him goes to the side. */
internal val TraversalComponent.climbsAside: Boolean
    get() = pose == TraversalComponent.WALL_SIDE || pose == TraversalComponent.WALL_SIDE_LEFT

/** From the side clip into the up or down clip, which starts at its beginning. */
internal fun TraversalComponent.leaveAside(push: Float, threshold: Float) {
    if (climbsAside && abs(push) >= threshold) time = 0f
}

/** The wall beside him, as far as his hand reaches for it. */
internal class SideWall(private val hold: ClimbHold, private val tuning: ClimbTuning, private val probe: Probe) {

    /**
     * [way]: 1 to his right, -1 to his left. There is wall for the hand and the foot he puts out, and nothing in front
     * of it.
     */
    fun goesOn(way: Float): Boolean = listOf(tuning.handHeight, tuning.footHeight).all { height ->
        val from = hold.up(height)
        val reach = Vector3f(from).fma(way * tuning.sideReach, hold.right)
        val face = if (probe.ray(from, reach) == null) face(reach) else null
        face != null && level(face).dot(hold.normal) >= MIN_ALONG
    }

    /** The feet at [feet] in front of the face there, which he turns to as it turns, at most [turn] radians. */
    fun along(feet: Vector3f, turn: Float): Vector3f {
        val height = tuning.climbProbeHeight
        val face = face(Vector3f(feet).add(0f, height, 0f).fma(-hold.slope * height, hold.normal)) ?: return feet
        val to = level(face)
        val angle = hold.normal.angleSigned(to, WORLD_UP)
        hold.normal.rotateY(angle.coerceIn(-turn, turn))
        return Vector3f(face.point).fma(tuning.wallGap + hold.slope * height, hold.normal).setComponent(1, feet.y)
    }

    private fun face(from: Vector3f): PhysicsHit? =
        probe.ray(from, Vector3f(from).fma(-tuning.wallGap - DEPTH, hold.normal))
            ?.takeIf { abs(it.normal.y) < STEEP && ClimbPlanner.climbableOf(it.gameObject)?.kind == hold.kind }

    private fun level(face: PhysicsHit) = Vector3f(face.normal).setComponent(1, 0f).normalize()

    private companion object {
        /** Metres behind the face where it still counts, as it may turn away. */
        const val DEPTH = 0.3f

        /** |normal.y| of a face, not a top. */
        const val STEEP = 0.5f

        /** The wall may turn by 20 degrees. */
        val MIN_ALONG = cos(Math.toRadians(20.5)).toFloat()
    }
}
