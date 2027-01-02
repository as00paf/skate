package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.ground.GroundMath
import com.pafoid.skate.engine.gameplay.ground.GroundMotion
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.gameplay.ground.StepClimb
import com.pafoid.skate.engine.gameplay.ground.StepLead
import com.pafoid.skate.engine.gameplay.ground.StepNose
import com.pafoid.skate.engine.gameplay.ground.StepPath
import com.pafoid.skate.engine.gameplay.ground.StepScan
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.utils.WORLD_UP
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.tan

/**
 * Finds the steps around a character on foot and the way of its feet over them, up a step and up or down a stair. Off a
 * single step down it falls, and walks on meanwhile when the step is a low one. One that steps up onto a step at a walk
 * ([TraversalComponent.stepUp]) runs over it instead.
 */
internal class StepWalker(private val queries: GroundQueries) {

    private class Way(val noses: List<StepNose>, val descending: Boolean)

    private inner class Walk(
        go: GameObject, private val body: IPhysicsBody3D, val feet: Vector3f, private val state: GroundStateComponent,
    ) {
        val config = state.config
        val velocity = CharacterBodies.velocity(body)
        val speed = GroundMath.horizontalLength(velocity.x, velocity.z)

        /** A walker the step already stops has no velocity of its own left, so what it asks for leads. */
        private val heading = go.getComponent<MotionIntent>()?.takeIf { it.hasVelocity }?.velocity ?: velocity
        private val length = GroundMath.horizontalLength(heading.x, heading.z)
        val moves = length > MIN_HEADING
        private val ahead = if (moves) Vector3f(heading.x / length, 0f, heading.z / length) else Vector3f()
        private val back = Vector3f(ahead).negate()

        val radius = (body as? CharacterBody3D)?.radius
            ?: go.getComponent<CapsuleCollider3D>()?.radius ?: config.sampleRadius
        val highest = highestStep(go)
        private val mask = CharacterBodies.collisionMask(body)
        private val scan = StepScan(config.copy(stepHeight = highest + CLEARANCE), highest, ::cast)

        private fun cast(from: Vector3f, to: Vector3f) = queries.raycast(from, to, mask, body)?.fraction

        private fun highestStep(go: GameObject): Float {
            val native = (body as? CharacterBody3D)?.takeIf(CharacterBodies::isNative)?.stepHeight
            val own = minOf(config.stepHeight, native ?: config.stepHeight)
            val traversal = go.getComponent<TraversalComponent>()?.takeIf { it.enabled && it.stepUp && !it.active }
            val runs = traversal != null && (speed > traversal.climbTuning.stepUpMaxSpeed || state.climb.active)
            return if (runs) maxOf(own, traversal.bands.sanitized().stepMaxHeight) else own
        }

        fun ground(): Vector3f? {
            val found = state.ground.takeIf { it.found }?.distance ?: feet.let {
                val deepest = highest + radius
                cast(it, Vector3f(it).sub(0f, deepest, 0f))?.let { hit -> hit * deepest }
            }
            return found?.let { Vector3f(feet).sub(0f, it, 0f) }
        }

        /** Metres ahead or behind to the edge of a drop beside the feet; below 0 when they are past it. */
        fun drop(forward: Boolean): Float? = edgeAround(if (forward) ahead else back)

        /** A body just past an edge is still at its height, so the ground is taken from the other side of the feet. */
        private fun edgeAround(along: Vector3f): Float? {
            val near = config.sampleRadius + speed * STEP
            return scan.edge(Vector3f(feet).fma(-near, along), along, 2f * near)?.let { it - near }
        }

        /** The body touches a ramp before the rays under its feet see it. */
        fun levelAhead(): Boolean {
            val ground = ground() ?: return false
            val from = Vector3f(ground).fma(radius + speed * STEP, ahead).add(0f, LEVEL_REACH, 0f)
            val hit = cast(from, Vector3f(from).sub(0f, 2f * LEVEL_REACH, 0f)) ?: 1f
            return state.ground.slopeDeg <= LEVEL_DEG && abs(LEVEL_REACH - hit * 2f * LEVEL_REACH) <= LEVEL_HEIGHT
        }

        /** The feet are lifted onto the steps the ground probe takes; a higher one is ready before they get there. */
        fun lead(nose: StepNose): StepLead {
            val steepest = nose.rise * speed / config.maxSnapSpeed
            return if (nose.rise > config.stepHeight + FEET_SLACK) {
                StepLead(maxOf(nose.rise, steepest), EARLY + 2f * speed * STEP)
            } else {
                StepLead(maxOf(nose.rise * RUN_PER_RISE, steepest), 0f)
            }
        }

        fun up(ground: Vector3f): Way? {
            val reach = lead(StepNose(0f, 0f, highest)).run { ramp + early } + speed * STEP + radius * tan(ROLL_IN)
            val steps = scan.up(ground, ahead, maxOf(reach, config.stepProbeDistance), STEPS_AHEAD)
            if (steps.isEmpty()) return null
            val under = scan.down(ground, back, StepPath.MAX_TREAD, 1).map { it.copy(at = -it.at) }
            return Way(under + steps, descending = false)
        }

        fun down(ground: Vector3f): Way? {
            val below = scan.down(ground, ahead, StepPath.MAX_TREAD, STEPS_AHEAD)
            if (below.isEmpty() && !state.climb.active) return null
            val above = scan.up(ground, back, StepPath.MAX_TREAD, STEPS_BEHIND)
            val noses = below.reversed().map { it.copy(at = -it.at) } + above
            val slope = tan(config.maxSlopeDeg.toRadiansF())
            val stair = noses.filterIndexed { i, nose ->
                follows(nose, noses.getOrNull(i + 1), slope) || follows(noses.getOrNull(i - 1), nose, slope)
            }
            return if (stair.isEmpty()) null else Way(stair, descending = true)
        }
    }

    fun track(go: GameObject, state: GroundStateComponent, body: IPhysicsBody3D, feet: Vector3f) {
        val walk = Walk(go, body, feet, state)
        state.atEdge = false
        state.pastEdge = false
        val moves = go.getComponent<TraversalComponent>()?.active == true
        if (moves || thrown(state, walk) || !near(state)) {
            state.climb.cancel()
            return
        }
        val ground = walk.ground()
        val way = ground?.takeIf { walk.moves }?.let { walk.up(it) ?: walk.down(it) }
        val slanted = state.ground.slopeDeg > LEVEL_DEG || !state.ground.grounded
        if (walk.moves && way?.descending != false && slanted) levelOut(state, walk)
        if (!climbs(state.climb, walk, way, ground?.y) && !stepsOff(state, walk, ground?.y)) {
            state.climb.finish(feet, ground?.y, state.ground.standing)
        }
        if (state.climb.active) state.ground = GroundInfo(found = true, distance = 0f, grounded = true)
    }

    private fun climbs(climb: StepClimb, walk: Walk, way: Way?, ground: Float?): Boolean {
        if (ground == null || !walk.moves) return false
        return way?.let {
            val path = StepPath(it.noses, walk.radius, it.descending, walk::lead)
            climb.follow(walk.feet, ground, path, walk.speed, it.descending)
        } ?: climb.coast(walk.feet, ground)
    }

    private fun stepsOff(state: GroundStateComponent, walk: Walk, ground: Float?): Boolean {
        val drop = walk.feet.y - (ground ?: return false)
        val low = drop > state.groundedDistance && drop <= state.stepHeight + FEET_SLACK
        val falls = state.climb.falling && !state.climb.held(walk.feet, ground)
        val steps = low && (state.pastEdge || falls)
        if (steps) state.climb.fall(walk.feet, ground, walk.velocity.y)
        return steps
    }

    /** Bullet catches a runner on the joint of two level blocks and knocks him up; only a jump leaves the ground. */
    private fun thrown(state: GroundStateComponent, walk: Walk): Boolean {
        val rising = walk.velocity.y
        val climb = state.climb
        val limit = if (climb.active) climb.asked + THROWN else GroundMotion.risingLimit(state.ground, walk.velocity)
        val leaves = rising > limit
        val bumped = leaves && !climb.active && !state.jumping && near(state) && rising <= walk.speed * BUMP &&
            walk.levelAhead()
        if (bumped) climb.catchBump(rising)
        if (!leaves) state.jumping = false
        return leaves && !bumped
    }

    private fun follows(lower: StepNose?, upper: StepNose?, slope: Float): Boolean {
        if (lower == null || upper == null) return false
        val tread = upper.at - lower.at
        return tread <= StepPath.MAX_TREAD && lower.rise <= tread * slope
    }

    private fun near(state: GroundStateComponent) = state.climb.active || state.ground.grounded || state.wasGrounded

    /** Beside an edge some of the rays around the feet see the ground below it, and the drop looks like a slope. */
    private fun levelOut(state: GroundStateComponent, walk: Walk) {
        val edge = walk.drop(forward = true)
        state.atEdge = edge != null
        state.pastEdge = edge != null && edge <= 0f
        if (!state.atEdge && walk.drop(forward = false) == null) return
        val seen = state.ground
        if (seen.found && seen.distance <= state.groundedDistance) {
            state.ground = seen.copy(normal = Vector3f(WORLD_UP), slopeDeg = 0f, grounded = true, walkable = true)
        }
    }

    private companion object {
        const val MIN_HEADING = 1e-3f
        const val LEVEL_DEG = 1f
        const val LEVEL_HEIGHT = 0.005f
        const val LEVEL_REACH = 0.1f

        /** Metres per second over the speed asked for: more than an edge gives it, less than a jump. */
        const val THROWN = 3f

        /** The most a joint in the ground knocks a runner up, for each metre per second along it. */
        const val BUMP = 0.25f

        /** Metres above the highest step, so a ray over its top does not graze it: Bullet's hit a box 2 cm early. */
        const val CLEARANCE = 0.06f

        /** Metres of run before a single step for each metre of its height. */
        const val RUN_PER_RISE = 3.5f

        /** Metres before a high step where the body is up, besides two physics steps. */
        const val EARLY = 0.1f
        const val FEET_SLACK = 0.02f
        const val STEP = 1f / 60f

        /** Radians: half the slope of the steepest stair, by which a round foot meets a ramp early. */
        const val ROLL_IN = 0.45f
        const val STEPS_AHEAD = 3
        const val STEPS_BEHIND = 2
    }
}
