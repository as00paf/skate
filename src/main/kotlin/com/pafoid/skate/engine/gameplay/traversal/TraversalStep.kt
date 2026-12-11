package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IkProbes
import com.pafoid.skate.engine.physics3d.LedgeSearch
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f

/**
 * The traversal move playing (ANI-33 §4.4): the vault (slice i5); the ledge grab, hang, shimmy and climb up (slice i6);
 * the drop from a hang, the step-up, climbing a wall or a ladder and the run up a wall (GPL-61).
 */
enum class TraversalState { NONE, VAULT, GRAB, HANG, SHIMMY, CLIMB_UP, DROP, STEP_UP, WALL_CLIMB, LADDER, WALL_RUN }

/** What happened to a character's traversal this frame. */
enum class TraversalEvent {
    /** No move; locomotion moves the character. */
    NONE,

    /** A move started this frame (the body is kinematic from now on). */
    STARTED,

    /** A move goes on. */
    MOVING,

    /** The move ended this frame: the body is dynamic again, with the exit velocity. */
    FINISHED,

    /** The sensor offered a move and the character asked for it, but it was refused ([TraversalComponent.lastRefusal]). */
    REFUSED,
}

/** The body a traversal moves: where its feet are and how it moves. Physics in the game, a fake in tests. */
interface TraversalBody {
    /** World position of the feet. */
    val feet: Vector3f

    /** Kinematic: the move places it; dynamic: physics moves it. */
    var kinematic: Boolean

    /** Puts the feet at [feet], moving at [velocity] (m/s). */
    fun place(feet: Vector3f, velocity: Vector3f)

    /** Turns the body to [yaw] radians about +Y (0 = +Z). */
    fun face(yaw: Float)
}

/** This frame's input to a traversal: the facing, the horizontal speed, the ground, the jump press and the stick. */
data class TraversalInput(
    /** Horizontal facing (unit). */
    val forward: Vector3f,
    val speed: Float,
    val grounded: Boolean,
    val jumpPressed: Boolean,
    /** The stick in the world, horizontal, length 0..1 (while hanging: sideways shimmies, toward the wall climbs, away drops). */
    val move: Vector3f = Vector3f(),
    /** Let go of a ledge (the crouch action). */
    val dropPressed: Boolean = false,
    val layerMask: Int = ALL_LAYERS,
    val exclude: IPhysicsBody3D? = null,
)

/**
 * The traversal rules (GPL-55 vault, GPL-56 ledges), free of ECS, window and GL. All state is in the
 * [TraversalComponent]. Each frame, standing on the ground and not in a move, the sensor reads what is ahead:
 *
 * - a VAULT starts on a jump press (contextual jump, human Q5) or, with `autoVault`, at `autoVaultSpeed` or faster;
 *   the body follows the warped path and leaves with the run-up's speed;
 * - a LEDGE is grabbed on a jump press: the body jumps up to the hang under the edge (GRAB), then HANGs, kinematic and
 *   attached to the edge. While hanging, the stick sideways SHIMMIES along the edge, stopping where it ends; the jump or
 *   the stick toward the wall climbs up (CLIMB_UP) when there is room to stand on the top; the crouch or the stick away
 *   from the wall DROPs: the drop clip plays until the hands leave, then the body is dynamic again and falls.
 * - (GPL-61) walking into a step between `stepUpMinHeight` and the step band's top STEPs UP onto it; a jump at a ledge
 *   at `wallRunSpeed` or faster runs up the wall (WALL_RUN) onto its top; a jump at a climbable wall (WALL_CLIMB) or
 *   ladder (LADDER; walking into it also climbs it) climbs it: the stick toward it goes up, away goes down (down to the
 *   ground, where it ends), crouch lets go, and once the wall ends under the hands it climbs up onto the top when there
 *   is room. These moves follow their clip's root movement ([MoveClip]) with the clip's warp windows.
 * - (GPL-80) in the air, with `airGrab`, a LEDGE ahead is grabbed without a press, `regrabDelay` after the last move.
 */
class TraversalStep(private val queries: ScenePhysicsQueries) {

    private val probes = IkProbes(queries)
    private val point = Vector3f()
    private val velocity = Vector3f()

    /** Advances [c] by [dt] for [body] from [input]. A body moved away from the move (a teleport) ends it. */
    fun update(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float): TraversalEvent {
        c.regrabIn = (c.regrabIn - dt).coerceAtLeast(0f)
        val placed = c.placedFeet
        if (c.active && placed != null && placed.distance(body.feet) > TELEPORT_DISTANCE) return finish(c, body, null, null)
        val event = when (c.state) {
            TraversalState.VAULT -> advance(c, body, dt)
            TraversalState.GRAB -> grabbing(c, body, dt)
            TraversalState.HANG, TraversalState.SHIMMY -> hanging(c, body, input, dt)
            TraversalState.CLIMB_UP -> climbing(c, body, dt)
            TraversalState.DROP, TraversalState.STEP_UP, TraversalState.WALL_RUN -> following(c, body, dt)
            TraversalState.WALL_CLIMB, TraversalState.LADDER -> onWall(c, body, input, dt)
            TraversalState.NONE -> idle(c, body, input)
        }
        c.placedFeet = if (c.active) Vector3f(body.feet) else null
        return event
    }

    private fun idle(c: TraversalComponent, body: TraversalBody, input: TraversalInput): TraversalEvent {
        val sensor = c.sensor ?: TraversalSensor(probes, c.bands.sanitized()).also { c.sensor = it }
        sensor.bands = c.bands.sanitized()
        if (!(c.vault || c.ledge || c.stepUp || c.wallRun || c.climb)) return TraversalEvent.NONE
        if (!input.grounded) return airborne(c, body, input, sensor)
        val feet = body.feet
        if (c.climb) {
            val ahead = ClimbPlanner.find(feet, input.forward, c.climbTuning, queries, input.layerMask, input.exclude)
            if (ahead != null && (input.jumpPressed || (ahead.kind == ClimbKind.LADDER && towards(input, ahead.normal, c)))) {
                return startClimb(c, body, ahead)
            }
        }
        val reading = sensor.sense(feet, input.forward, layerMask = input.layerMask, exclude = input.exclude)
        c.lastReading = sensor.lastReading
        if (c.wallRun && input.jumpPressed && input.speed >= c.climbTuning.wallRunSpeed) {
            // A run-up: the ledge is looked for farther than a grab's; refused (too near to fit the clip, no room on
            // the top), a ledge in reach is grabbed as usual.
            wallRunEdge(c, feet, input, sensor.bands)?.let { if (startWallRun(c, body, input, it) == TraversalEvent.STARTED) return TraversalEvent.STARTED }
        }
        return when {
            reading?.move == TraversalMove.VAULT && c.vault && wants(c, input) -> startVault(c, body, input, reading, sensor.bands)
            reading?.move == TraversalMove.LEDGE && c.ledge && input.jumpPressed -> startGrab(c, body, input, reading)
            reading?.move == TraversalMove.STEP && c.stepUp && reading.height >= c.climbTuning.stepUpMinHeight &&
                input.speed <= c.climbTuning.stepUpMaxSpeed && (input.jumpPressed || towards(input, Vector3f(input.forward).negate(), c)) ->
                startStepUp(c, body, input, reading)
            else -> TraversalEvent.NONE
        }
    }

    /** In the air: a ledge at hand height ahead is caught (GPL-80), unless the last move ended under `regrabDelay` ago. */
    private fun airborne(c: TraversalComponent, body: TraversalBody, input: TraversalInput, sensor: TraversalSensor): TraversalEvent {
        if (!c.ledge || !c.airGrab || c.regrabIn > 0f) return TraversalEvent.NONE
        val reading = sensor.sense(body.feet, input.forward, layerMask = input.layerMask, exclude = input.exclude)
        c.lastReading = sensor.lastReading
        return if (reading?.move == TraversalMove.LEDGE) startGrab(c, body, input, reading) else TraversalEvent.NONE
    }

    /** The stick pushes toward a face whose normal is [normal] (away from it toward the character). */
    private fun towards(input: TraversalInput, normal: Vector3f, c: TraversalComponent): Boolean =
        -input.move.dot(normal) >= c.ledgeTuning.stickThreshold

    /**
     * The ledge a wall run goes up: an edge from `wallRunMinHeight` to the ledge band's top within `wallRunReach`
     * ahead, faced within the sensor's yaw band.
     */
    private fun wallRunEdge(c: TraversalComponent, feet: Vector3f, input: TraversalInput, bands: TraversalBands): TraversalResult? {
        val tuning = c.climbTuning
        if (tuning.wallRunMinHeight >= bands.ledgeMaxHeight) return null
        val search = LedgeSearch(reach = tuning.wallRunReach, minHeight = tuning.wallRunMinHeight, maxHeight = bands.ledgeMaxHeight)
        val edge = probes.findLedge(feet, input.forward, IkProbes.UP, search, input.layerMask, input.exclude) ?: return null
        val facing = -Vector3f(edge.wallNormal).setComponent(1, 0f).normalize().dot(Vector3f(input.forward).setComponent(1, 0f).normalize())
        if (facing < kotlin.math.cos(Math.toRadians(bands.maxYawDegrees.toDouble())).toFloat() - 1e-4f) return null
        val distance = Vector3f(edge.point).sub(feet).dot(Vector3f(edge.wallNormal).negate())
        return TraversalResult(TraversalMove.LEDGE, Vector3f(edge.point), Vector3f(edge.wallNormal), edge.height, distance, gameObject = edge.gameObject)
    }

    /** [key]'s clip from the Animator ([TraversalComponent.clipSource]), else [fallback]; with [fallback]'s windows when it lacks them. */
    private fun clipOf(c: TraversalComponent, key: String, fallback: MoveClip): MoveClip {
        val name = c.animationOf(key) ?: return fallback
        val source = c.clipSource ?: return fallback
        // Not cached while missing: the Animator loads its clips after the scene opens.
        val clip = c.clipCache[name] ?: source.clip(name, fallback.loop)?.also { c.clipCache[name] = it } ?: return fallback
        return clip.withWindowsOf(fallback)
    }

    private fun startStepUp(c: TraversalComponent, body: TraversalBody, input: TraversalInput, reading: TraversalResult): TraversalEvent {
        val clip = clipOf(c, TraversalState.STEP_UP.name, MoveClips.STEP_UP)
        val plan = ClimbPlanner.stepUp(body.feet, input.forward, input.speed, reading, clip, c.climbTuning, c.ledgeTuning, queries, input.layerMask, input.exclude)
            ?: return TraversalEvent.NONE
        return startFollowing(c, body, TraversalState.STEP_UP, plan)
    }

    private fun startWallRun(c: TraversalComponent, body: TraversalBody, input: TraversalInput, reading: TraversalResult): TraversalEvent {
        val clip = clipOf(c, TraversalState.WALL_RUN.name, MoveClips.WALL_RUN)
        val plan = ClimbPlanner.wallRun(body.feet, reading.edge, reading.wallNormal, reading.gameObject, clip, c.climbTuning, c.ledgeTuning, queries, input.layerMask, input.exclude)
        val event = startFollowing(c, body, TraversalState.WALL_RUN, plan)
        if (event == TraversalEvent.STARTED) {
            val normal = Vector3f(reading.wallNormal).setComponent(1, 0f).normalize()
            c.hold = LedgeHold(Vector3f(reading.edge), normal, LedgePlanner.rightOf(Vector3f(normal).negate()), -1f, 1f, 0f, reading.gameObject)
        }
        return event
    }

    private fun startFollowing(c: TraversalComponent, body: TraversalBody, state: TraversalState, plan: ClimbPlanner.Plan): TraversalEvent {
        c.lastClimbRefusal = plan.refusal
        val move = plan.move ?: return TraversalEvent.REFUSED
        c.move = move
        c.state = state
        c.pose = ""
        c.time = 0f
        body.kinematic = true
        body.face(move.path.first().yaw)
        return TraversalEvent.STARTED
    }

    private fun startClimb(c: TraversalComponent, body: TraversalBody, hold: ClimbHold): TraversalEvent {
        c.climbHold = hold
        c.state = if (hold.kind == ClimbKind.LADDER) TraversalState.LADDER else TraversalState.WALL_CLIMB
        c.pose = ""
        c.time = 0f
        body.kinematic = true
        body.face(hold.yaw)
        body.place(Vector3f(hold.feet), ZERO)
        return TraversalEvent.STARTED
    }

    private fun startVault(c: TraversalComponent, body: TraversalBody, input: TraversalInput, reading: TraversalResult, bands: TraversalBands): TraversalEvent {
        val result = VaultPlanner.plan(body.feet, input.speed, reading, c.vaultTuning, bands, queries, input.layerMask, input.exclude)
        c.lastRefusal = result.refusal
        val plan = result.plan ?: return TraversalEvent.REFUSED
        c.plan = plan
        c.state = TraversalState.VAULT
        c.time = 0f
        body.kinematic = true
        body.face(plan.yaw)
        return TraversalEvent.STARTED
    }

    private fun startGrab(c: TraversalComponent, body: TraversalBody, input: TraversalInput, reading: TraversalResult): TraversalEvent {
        val grab = LedgePlanner.grab(body.feet, reading, c.ledgeTuning, queries, input.layerMask, input.exclude)
        c.lastLedgeRefusal = grab.refusal
        val hold = grab.hold ?: return TraversalEvent.REFUSED
        c.hold = hold
        c.path = grab.path
        c.state = TraversalState.GRAB
        c.time = 0f
        body.kinematic = true
        body.face(hold.yaw)
        return TraversalEvent.STARTED
    }

    /**
     * Climbing out of water at an edge (GPL-69, GPL-29 §3 `CLIMB_OUT`): a swimmer at the surface pressed jump. An edge
     * ahead whose top is from [minHeight] to [maxHeight] above the feet, with room to stand on it, starts the ledge
     * CLIMB_UP from where the swimmer is (no grab or hang); STARTED. No such edge: NONE; an edge in reach but refused
     * (too short, blocked, no room on the top): REFUSED. Either way the caller hops instead.
     */
    fun climbOut(c: TraversalComponent, body: TraversalBody, input: TraversalInput, minHeight: Float, maxHeight: Float): TraversalEvent {
        if (!c.climbOut || c.active) return TraversalEvent.NONE
        val bands = c.bands.sanitized().copy().also { it.ledgeMaxHeight = maxOf(it.ledgeMaxHeight, maxHeight) }
        val reading = TraversalSensor(probes, bands).sense(body.feet, input.forward, layerMask = input.layerMask, exclude = input.exclude)
            ?: return TraversalEvent.NONE
        if (reading.move != TraversalMove.LEDGE && reading.move != TraversalMove.VAULT) return TraversalEvent.NONE
        if (reading.height < minHeight || reading.height > maxHeight) return TraversalEvent.NONE
        val grab = LedgePlanner.grab(body.feet, reading, c.ledgeTuning, queries, input.layerMask, input.exclude)
        c.lastLedgeRefusal = grab.refusal
        val hold = grab.hold ?: return TraversalEvent.REFUSED
        val path = LedgePlanner.climb(hold, c.ledgeTuning, queries, input.layerMask, input.exclude)
        if (path == null) {
            c.lastLedgeRefusal = LedgeRefusal.NO_ROOM
            return TraversalEvent.REFUSED
        }
        c.hold = hold
        c.path = path
        c.state = TraversalState.CLIMB_UP
        c.time = 0f
        body.kinematic = true
        body.face(hold.yaw)
        return TraversalEvent.STARTED
    }

    /** Whether the character asks for the vault: a jump press, or running into it fast enough with auto-vault on. */
    fun wants(c: TraversalComponent, input: TraversalInput): Boolean =
        input.jumpPressed || (c.autoVault && input.speed >= c.autoVaultSpeed)

    private fun advance(c: TraversalComponent, body: TraversalBody, dt: Float): TraversalEvent {
        val plan = c.plan ?: return finish(c, body, null, null)
        c.time = (c.time + dt * plan.rate).coerceAtMost(plan.duration)
        point.set(MotionWarp.sample(plan.path, c.time).position)
        if (c.time >= plan.duration) return finish(c, body, plan.landing, plan.exitVelocity)
        moveTo(body, point, dt)
        return TraversalEvent.MOVING
    }

    /** The jump up to the hang; on arrival, HANG. */
    private fun grabbing(c: TraversalComponent, body: TraversalBody, dt: Float): TraversalEvent {
        val hold = c.hold ?: return finish(c, body, null, null)
        val path = c.path ?: return finish(c, body, null, null)
        c.time = (c.time + dt).coerceAtMost(path.duration)
        if (c.time >= path.duration) {
            body.place(hold.feet(c.ledgeTuning, point), ZERO)
            c.state = TraversalState.HANG
            c.path = null
            c.time = 0f
            return TraversalEvent.MOVING
        }
        moveTo(body, path.at(c.time), dt)
        return TraversalEvent.MOVING
    }

    /** Hanging: drop, climb up, shimmy along the edge, or stay. */
    private fun hanging(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float): TraversalEvent {
        val hold = c.hold ?: return finish(c, body, null, null)
        val tuning = c.ledgeTuning
        val push = -input.move.dot(hold.normal)
        val strafe = input.move.dot(hold.right)
        if (input.dropPressed || push <= -tuning.stickThreshold) {
            // Let go: the drop clip until the hands leave, then dynamic, pushed off the wall; gravity takes it from there.
            c.move = ClimbPlanner.drop(hold, clipOf(c, TraversalState.DROP.name, MoveClips.DROP), tuning, tuning.dropPush)
            c.state = TraversalState.DROP
            c.pose = ""
            c.time = 0f
            return TraversalEvent.MOVING
        }
        if (input.jumpPressed || push >= tuning.stickThreshold) {
            val path = LedgePlanner.climb(hold, tuning, queries, input.layerMask, input.exclude)
            c.lastLedgeRefusal = if (path == null) LedgeRefusal.NO_ROOM else null
            if (path != null) {
                c.path = path
                c.state = TraversalState.CLIMB_UP
                c.time = 0f
                return TraversalEvent.MOVING
            }
            if (input.jumpPressed) {
                body.place(hold.feet(tuning, point), ZERO)
                return TraversalEvent.REFUSED
            }
        }
        if (kotlin.math.abs(strafe) >= tuning.stickThreshold) {
            hold.offset = LedgePlanner.shimmy(hold, strafe, tuning, dt)
            c.state = TraversalState.SHIMMY
            c.pose = if (strafe < 0f) TraversalComponent.SHIMMY_LEFT else ""
        } else {
            c.state = TraversalState.HANG
            c.pose = ""
        }
        moveTo(body, hold.feet(tuning, Vector3f()), dt)
        return TraversalEvent.MOVING
    }

    /** Up the wall and onto the top; at the end the body stands there, dynamic. */
    private fun climbing(c: TraversalComponent, body: TraversalBody, dt: Float): TraversalEvent {
        val path = c.path ?: return finish(c, body, null, null)
        c.time = (c.time + dt).coerceAtMost(path.duration)
        if (c.time >= path.duration) return finish(c, body, path.end, ZERO)
        moveTo(body, path.at(c.time), dt)
        return TraversalEvent.MOVING
    }

    /** A step-up, wall run or drop: along its path; at its release the body is dynamic again with the move's exit speed. */
    private fun following(c: TraversalComponent, body: TraversalBody, dt: Float): TraversalEvent {
        val move = c.move ?: return finish(c, body, null, null)
        c.time = (c.time + dt).coerceAtMost(move.release)
        if (c.time >= move.release) return finish(c, body, move.at(move.release), move.exit)
        moveTo(body, move.at(c.time), dt)
        return TraversalEvent.MOVING
    }

    /**
     * Climbing a wall or a ladder: the stick toward it climbs up by the up clip's rise over [dt] (the clip's own pace),
     * away climbs down (the wall's down clip; a ladder's up clip backward) until the feet reach the ground, where the
     * climb ends. Once the wall ends under the hands, it climbs up onto the top when there is room, else it stays.
     * Crouch lets go: dynamic again, pushed off.
     */
    private fun onWall(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float): TraversalEvent {
        val hold = c.climbHold ?: return finish(c, body, null, null)
        val tuning = c.climbTuning
        if (input.dropPressed) return finish(c, body, Vector3f(hold.feet), Vector3f(hold.normal).mul(c.ledgeTuning.dropPush))
        val push = -input.move.dot(hold.normal)
        val threshold = c.ledgeTuning.stickThreshold
        val ladder = hold.kind == ClimbKind.LADDER
        val up = if (ladder) clipOf(c, TraversalState.LADDER.name, MoveClips.LADDER) else clipOf(c, TraversalState.WALL_CLIMB.name, MoveClips.WALL_UP)
        val rise = when {
            push >= threshold -> {
                c.pose = ""
                up.at(c.time + dt).y - up.at(c.time).y
            }
            push <= -threshold -> if (ladder) {
                c.pose = ""
                -(up.at(c.time + dt).y - up.at(c.time).y)
            } else {
                c.pose = TraversalComponent.WALL_CLIMB_DOWN
                val down = clipOf(c, TraversalComponent.WALL_CLIMB_DOWN, MoveClips.WALL_DOWN)
                down.at(c.time + dt).y - down.at(c.time).y
            }
            else -> {
                body.place(Vector3f(hold.feet), ZERO)
                return TraversalEvent.MOVING
            }
        }
        c.time += dt
        val next = Vector3f(hold.feet).add(0f, rise, 0f)
        if (push < 0f) {
            val ground = ClimbPlanner.groundUnder(hold.feet, hold.feet.y - next.y + GROUND_REACH, queries, input.layerMask, input.exclude)
            if (ground != null && ground.y >= next.y - GROUND_REACH) return finish(c, body, Vector3f(hold.feet.x, ground.y, hold.feet.z), ZERO)
        } else if (!ClimbPlanner.wallAt(hold, next, tuning.handHeight, tuning, queries, input.layerMask, input.exclude)) {
            // The wall ends under the hands: onto the top, when there is one with room to stand.
            val edge = ClimbPlanner.topEdge(hold, next, tuning, queries, input.layerMask, input.exclude)
            if (edge != null) {
                val ledge = ClimbPlanner.holdAtTop(hold, edge, next, queries, input.layerMask, input.exclude)
                val path = LedgePlanner.climb(ledge, c.ledgeTuning, queries, input.layerMask, input.exclude)
                c.lastLedgeRefusal = if (path == null) LedgeRefusal.NO_ROOM else null
                if (path != null) {
                    hold.feet.set(next)
                    body.place(Vector3f(next), ZERO)
                    c.hold = ledge
                    c.path = path
                    c.climbHold = null
                    c.state = TraversalState.CLIMB_UP
                    c.pose = ""
                    c.time = 0f
                    return TraversalEvent.MOVING
                }
            }
            body.place(Vector3f(hold.feet), ZERO)
            return TraversalEvent.MOVING
        }
        moveTo(body, next, dt)
        hold.feet.set(next)
        return TraversalEvent.MOVING
    }

    /** Places the body at [to], moving at the speed that took it there this frame. */
    private fun moveTo(body: TraversalBody, to: Vector3f, dt: Float) {
        velocity.set(to).sub(body.feet).div(dt.coerceAtLeast(MIN_DT))
        body.place(to, velocity)
    }

    /** Ends the move with the body at [at] moving at [exit] (when given), back to a dynamic body. */
    private fun finish(c: TraversalComponent, body: TraversalBody, at: Vector3f?, exit: Vector3f?): TraversalEvent {
        if (at != null && exit != null) body.place(Vector3f(at), Vector3f(exit))
        body.kinematic = false
        c.state = TraversalState.NONE
        c.plan = null
        c.hold = null
        c.path = null
        c.climbHold = null
        c.move = null
        c.pose = ""
        c.time = 0f
        c.sensor?.reset()
        c.regrabIn = c.regrabDelay
        c.placedFeet = null
        return TraversalEvent.FINISHED
    }

    private companion object {
        const val MIN_DT = 1e-4f
        /** Climbing down, the ground this close under the feet ends the climb (m). */
        const val GROUND_REACH = 0.05f
        /** A body this far (m) from where its move put it last frame was moved by something else. */
        const val TELEPORT_DISTANCE = 1.5f
        /** A fresh zero vector (the body keeps what it is given). */
        val ZERO: Vector3f get() = Vector3f()
    }
}
