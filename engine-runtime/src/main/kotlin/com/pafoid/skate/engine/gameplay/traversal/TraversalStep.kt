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
import kotlin.math.abs
import kotlin.math.cos

enum class TraversalState {
    NONE, VAULT, GRAB, HANG, SHIMMY, CLIMB_UP, DROP, STEP_UP, WALL_CLIMB, LADDER, WALL_RUN,
    POLE, BARS, SWING, WALL_RUN_SIDE,
}

enum class TraversalEvent {
    /** Locomotion moves the character. */
    NONE,

    /** The body is kinematic from now on. */
    STARTED,

    MOVING,

    /** The body is dynamic again, with the exit velocity. */
    FINISHED,

    /** See [TraversalComponent.lastRefusal]. */
    REFUSED,
}

/** Physics in the game, a fake in tests. */
interface TraversalBody {
    val feet: Vector3f

    /** Kinematic: the move places it; dynamic: physics moves it. */
    var kinematic: Boolean

    fun place(feet: Vector3f, velocity: Vector3f)

    /** Radians about +Y, 0 = +Z. */
    fun face(yaw: Float)
}

data class TraversalInput(
    /** Unit, horizontal. */
    val forward: Vector3f,
    val speed: Float,
    val grounded: Boolean,
    val jumpPressed: Boolean,
    /** World, horizontal, length 0..1. While hanging: sideways shimmies, toward the wall climbs, away drops. */
    val move: Vector3f = Vector3f(),
    /** The crouch action. */
    val dropPressed: Boolean = false,
    val layerMask: Int = ALL_LAYERS,
    val exclude: IPhysicsBody3D? = null,
)

/**
 * All state is in the [TraversalComponent]. A move follows the object it is played on when that moves or turns, and who
 * lets go keeps its speed. Each frame on the ground and not in a move, the sensor reads ahead:
 *
 * - a VAULT starts on a jump press or, with `autoVault`, at `autoVaultSpeed`; it leaves with the run-up's speed. Too
 *   close to the box for its clip, a jump press climbs onto the box instead (CLIMB_UP);
 * - a LEDGE is grabbed on a jump press, then HANGs kinematic on the edge. The stick sideways SHIMMIES, the jump or the
 *   stick toward the wall climbs up when there is room on the top, crouch or the stick away DROPs;
 * - a low step STEPs UP; a jump at a ledge at `wallRunSpeed` runs up the wall; a jump at a climbable wall or ladder
 *   climbs it (toward goes up, away down until the ground, crouch lets go, the top is climbed onto when there is room);
 *   a POLE likewise, but crouch slides down it and jump leaps off;
 * - in the air, with `wallRun`, a wall beside the body near parallel to the run is run along (WALL_RUN_SIDE) until
 *   it ends, the run's time is up or the ground; jump kicks off it, crouch drops;
 * - in the air, with `climb`, a pole ahead, monkey BARS above or a SWING bar is caught; with `airGrab`, a ledge ahead.
 *   On BARS the stick moves the hands along, crouch or jump lets go. On a SWING the stick pumps, jump lets go with the
 *   swing's speed, crouch drops. Nothing is caught under `regrabDelay` after the last move.
 */
class TraversalStep(internal val queries: ScenePhysicsQueries) {

    private val probes = IkProbes(queries)
    private val point = Vector3f()
    private val velocity = Vector3f()

    /** A body moved away from the move (a teleport) ends it. */
    fun update(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float): TraversalEvent {
        c.regrabIn = (c.regrabIn - dt).coerceAtLeast(0f)
        c.refusal = null
        val placed = c.placedFeet
        if (c.active && placed != null && placed.distance(body.feet) > TELEPORT_DISTANCE) return finish(c, body, null, null)
        c.follow(body, dt)
        val event = when (c.state) {
            TraversalState.VAULT -> advance(c, body, dt)
            TraversalState.GRAB -> grabbing(c, body, dt)
            TraversalState.HANG, TraversalState.SHIMMY -> hanging(c, body, input, dt)
            TraversalState.CLIMB_UP -> climbing(c, body, dt)
            TraversalState.DROP, TraversalState.STEP_UP, TraversalState.WALL_RUN -> following(c, body, dt)
            TraversalState.WALL_CLIMB, TraversalState.LADDER, TraversalState.POLE -> onWall(c, body, input, dt)
            TraversalState.BARS, TraversalState.SWING, TraversalState.WALL_RUN_SIDE -> airHold(c, body, input, dt)
            TraversalState.NONE -> idle(c, body, input)
        }
        if (event == TraversalEvent.STARTED) c.refusal = null
        c.placedFeet = if (c.active) Vector3f(body.feet) else null
        c.carrier.hold(c.obstacle)
        return event
    }

    /** A run-up looks for the ledge farther than a grab. If it is refused, a ledge in reach is grabbed as usual. */
    private fun idle(c: TraversalComponent, body: TraversalBody, input: TraversalInput): TraversalEvent {
        val sensor = c.sensor ?: TraversalSensor(probes, c.bands.sanitized()).also { c.sensor = it }
        sensor.bands = c.bands.sanitized()
        if (!(c.vault || c.ledge || c.stepUp || c.wallRun || c.climb)) return TraversalEvent.NONE
        if (!input.grounded) return airborne(c, body, input, sensor)
        val feet = body.feet
        if (c.climb) {
            val ahead = ClimbPlanner.find(feet, input.forward, c.climbTuning, queries, input.layerMask, input.exclude)
            val walkIn = ahead?.kind == ClimbKind.LADDER && towards(input, ahead.normal, c)
            val wants = input.jumpPressed || walkIn
            ahead?.takeIf { wants && it.kind in FACING }?.let { return startClimb(c, body, it, input) }
        }
        val reading = sensor.sense(feet, input.forward, layerMask = input.layerMask, exclude = input.exclude)
        c.lastReading = sensor.lastReading
        if (c.wallRun && input.jumpPressed && input.speed >= c.climbTuning.wallRunSpeed) {
            wallRunEdge(c, feet, input, sensor.bands)?.let { if (startWallRun(c, body, input, it) == TraversalEvent.STARTED) return TraversalEvent.STARTED }
        }
        val event = when {
            reading?.move == TraversalMove.VAULT && c.vault && wants(c, input) -> startVault(c, body, input, reading, sensor.bands)
            reading?.move == TraversalMove.LEDGE && c.ledge && input.jumpPressed -> startGrab(c, body, input, reading)
            reading?.move == TraversalMove.STEP && c.stepUp && reading.height >= c.climbTuning.stepUpMinHeight &&
                input.speed <= c.climbTuning.stepUpMaxSpeed && (input.jumpPressed || towards(input, Vector3f(input.forward).negate(), c)) ->
                startStepUp(c, body, input, reading)
            reading == null && c.vault && input.jumpPressed && c.lastReading.refusal == TraversalRefusal.TOO_NEAR ->
                startClimbUp(c, body, input, c.lastReading, overBox = true)
            else -> TraversalEvent.NONE
        }
        if (event == TraversalEvent.NONE && input.jumpPressed && c.refusal == null) {
            refuseAhead(c, feet, input) { wallRunEdge(c, feet, input, sensor.bands) }
        }
        return event
    }

    /** Not under `regrabDelay` after the last move ended, so letting go does not catch the same edge again. */
    private fun airborne(c: TraversalComponent, body: TraversalBody, input: TraversalInput, sensor: TraversalSensor): TraversalEvent {
        val waits = c.regrabIn > 0f
        val caught = if (waits) null else caughtInAir(c, body, input)
        val grabs = c.ledge && c.airGrab
        if (caught != null || waits || !grabs) return caught ?: TraversalEvent.NONE
        val reading = sensor.sense(body.feet, input.forward, layerMask = input.layerMask, exclude = input.exclude)
        c.lastReading = sensor.lastReading
        return if (reading?.move == TraversalMove.LEDGE) startGrab(c, body, input, reading) else TraversalEvent.NONE
    }

    /** [normal] points away from the face, toward the character. */
    internal fun towards(input: TraversalInput, normal: Vector3f, c: TraversalComponent): Boolean =
        -input.move.dot(normal) >= c.ledgeTuning.stickThreshold

    /** From `wallRunMinHeight` to the ledge band's top within `wallRunReach`, within the sensor's yaw band. */
    private fun wallRunEdge(c: TraversalComponent, feet: Vector3f, input: TraversalInput, bands: TraversalBands): TraversalResult? {
        val tuning = c.climbTuning
        if (tuning.wallRunMinHeight >= bands.ledgeMaxHeight) return null
        val search = LedgeSearch(reach = tuning.wallRunReach, minHeight = tuning.wallRunMinHeight, maxHeight = bands.ledgeMaxHeight)
        val edge = probes.findLedge(feet, input.forward, IkProbes.UP, search, input.layerMask, input.exclude) ?: return null
        val facing = -Vector3f(edge.wallNormal).setComponent(1, 0f).normalize().dot(Vector3f(input.forward).setComponent(1, 0f).normalize())
        if (facing < cos(Math.toRadians(bands.maxYawDegrees.toDouble())).toFloat() - 1e-4f) return null
        val distance = Vector3f(edge.point).sub(feet).dot(Vector3f(edge.wallNormal).negate())
        return TraversalResult(TraversalMove.LEDGE, Vector3f(edge.point), Vector3f(edge.wallNormal), edge.height, distance, gameObject = edge.gameObject)
    }

    /**
     * With [fallback]'s windows when the Animator's clip lacks them. Not cached while the clip is missing, as the
     * Animator loads its clips after the scene opens.
     */
    internal fun clipOf(c: TraversalComponent, key: String, fallback: MoveClip): MoveClip {
        val name = c.animationOf(key)
        val source = c.clipSource
        val clip = if (name == null || source == null) {
            null
        } else {
            c.clipCache[name] ?: source.clip(name, fallback.loop)?.also { c.clipCache[name] = it }
        }
        return clip?.withWindowsOf(fallback) ?: fallback
    }

    /** The clip the Animator shows for the current pose; null when it has none. */
    internal fun shownClip(c: TraversalComponent): MoveClip? =
        clipFor(c, c.poseName, TraversalPose.loops(c.state))

    private fun clipFor(c: TraversalComponent, key: String, loop: Boolean): MoveClip? {
        val name = c.animationOf(key) ?: return null
        return c.clipCache[name] ?: c.clipSource?.clip(name, loop)?.also { c.clipCache[name] = it }
    }

    /** On the clip's path when it reaches the top. Null when there is no room to stand there. */
    private fun climbPath(c: TraversalComponent, hold: LedgeHold, input: TraversalInput, low: Boolean = false): MovePath? {
        val built = LedgePlanner.climb(hold, c.ledgeTuning, queries, input.layerMask, input.exclude) ?: return null
        val clip = clipFor(c, TraversalState.CLIMB_UP.name, loop = false)
        val limits = c.climbTuning.limits
        val onClip = clip?.let { LedgePlanner.climbOn(it, hold, built, limits, c.ledgeTuning.wallGap, low) }
        return onClip ?: built
    }

    private fun startStepUp(c: TraversalComponent, body: TraversalBody, input: TraversalInput, reading: TraversalResult): TraversalEvent {
        val clip = clipOf(c, TraversalState.STEP_UP.name, MoveClips.STEP_UP)
        val plan = ClimbPlanner.stepUp(body.feet, input.forward, input.speed, reading, clip, c.climbTuning, c.ledgeTuning, queries, input.layerMask, input.exclude)
            ?: return TraversalEvent.NONE
        return startFollowing(c, body, TraversalState.STEP_UP, plan, input)
    }

    private fun startWallRun(c: TraversalComponent, body: TraversalBody, input: TraversalInput, reading: TraversalResult): TraversalEvent {
        val clip = clipOf(c, TraversalState.WALL_RUN.name, MoveClips.WALL_RUN)
        val plan = ClimbPlanner.wallRun(body.feet, reading.edge, reading.wallNormal, reading.gameObject, clip, c.climbTuning, c.ledgeTuning, queries, input.layerMask, input.exclude)
        val event = startFollowing(c, body, TraversalState.WALL_RUN, plan, input)
        if (event == TraversalEvent.STARTED) {
            val normal = Vector3f(reading.wallNormal).setComponent(1, 0f).normalize()
            c.hold = LedgeHold(Vector3f(reading.edge), normal, LedgePlanner.rightOf(Vector3f(normal).negate()), -1f, 1f, 0f, reading.gameObject)
        }
        return event
    }

    private fun startFollowing(
        c: TraversalComponent, body: TraversalBody, state: TraversalState, plan: ClimbPlanner.Plan,
        input: TraversalInput,
    ): TraversalEvent {
        c.lastClimbRefusal = plan.refusal
        c.refuse(state, plan.refusal?.reason, input)
        val move = plan.move ?: return TraversalEvent.REFUSED
        c.move = move
        c.state = state
        c.pose = ""
        c.time = 0f
        body.kinematic = true
        body.face(move.yaw)
        return TraversalEvent.STARTED
    }

    internal fun startClimb(
        c: TraversalComponent, body: TraversalBody, found: ClimbHold, input: TraversalInput,
    ): TraversalEvent {
        val hold = if (found.kind == ClimbKind.POLE) {
            ClimbPlanner.ontoPole(found, body.feet, c.climbTuning, probeOf(input))
        } else {
            found
        }
        c.climbHold = hold
        c.state = when (hold.kind) {
            ClimbKind.LADDER -> TraversalState.LADDER
            ClimbKind.POLE -> TraversalState.POLE
            else -> TraversalState.WALL_CLIMB
        }
        c.pose = ""
        c.time = 0f
        body.kinematic = true
        body.face(hold.yaw)
        body.place(hold.placed, ZERO)
        return TraversalEvent.STARTED
    }

    private fun startVault(c: TraversalComponent, body: TraversalBody, input: TraversalInput, reading: TraversalResult, bands: TraversalBands): TraversalEvent {
        val run = VaultRun(body.feet, input.speed)
        val probe = probeOf(input)
        fun planned(move: VaultPath) = VaultPlanner.plan(run, reading, c.vaultTuning, move, probe)
        val onClip = clipFor(c, TraversalState.VAULT.name, loop = false)
            ?.let { VaultPath.of(it, c.vaultTuning) }?.let(::planned)?.takeIf { it.plan != null }
        val result = onClip ?: planned(VaultPath.builtIn(c.vaultTuning, bands))
        c.lastRefusal = result.refusal
        c.refuse(TraversalState.VAULT, result.refusal?.reason, input)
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
        c.refuse(TraversalState.GRAB, grab.refusal?.reason, input)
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
     * A swimmer pressed jump at the surface: an edge ahead from [minHeight] to [maxHeight] with room on the top starts the
     * CLIMB_UP from where the swimmer is (no grab or hang). NONE without an edge, REFUSED when blocked: the caller hops.
     */
    fun climbOut(c: TraversalComponent, body: TraversalBody, input: TraversalInput, minHeight: Float, maxHeight: Float): TraversalEvent {
        c.refusal = null
        if (!c.climbOut || c.active) return TraversalEvent.NONE
        val bands = c.bands.sanitized().also {
            it.vaultMaxHeight = it.stepMaxHeight
            it.ledgeMaxHeight = maxOf(it.ledgeMaxHeight, maxHeight)
        }
        val sensor = TraversalSensor(probes, bands)
        val reading = sensor.sense(body.feet, input.forward, layerMask = input.layerMask, exclude = input.exclude)
        refuseClimbOut(c, sensor.lastReading, body.feet, input, maxHeight)
        if (reading?.move != TraversalMove.LEDGE) return TraversalEvent.NONE
        if (reading.height < minHeight || reading.height > maxHeight) return TraversalEvent.NONE
        return startClimbUp(c, body, input, reading, overBox = false)
    }

    /** Onto the top from where the character is, without a grab or a hang. [overBox]: he stands at it, chest high. */
    private fun startClimbUp(
        c: TraversalComponent, body: TraversalBody, input: TraversalInput, reading: TraversalResult, overBox: Boolean,
    ): TraversalEvent {
        val grab = LedgePlanner.grab(body.feet, reading, c.ledgeTuning, queries, input.layerMask, input.exclude)
        val hold = grab.hold
        val path = hold?.let { climbPath(c, it, input, low = overBox) }
        c.lastLedgeRefusal = grab.refusal ?: LedgeRefusal.NO_ROOM.takeIf { path == null }
        c.refuse(TraversalState.CLIMB_UP, c.lastLedgeRefusal?.reason, input)
        if (hold == null || path == null) return TraversalEvent.REFUSED
        c.hold = hold
        val joined = path.startingAt(body.feet, CLIMB_JOIN, bodyToo = overBox)
        c.path = joined
        c.state = TraversalState.CLIMB_UP
        c.time = 0f
        c.placedFeet = joined.at(0f)
        body.kinematic = true
        body.face(hold.yaw)
        return TraversalEvent.STARTED
    }

    /** A jump press, or running into it fast enough with auto-vault on. */
    fun wants(c: TraversalComponent, input: TraversalInput): Boolean =
        input.jumpPressed || (c.autoVault && input.speed >= c.autoVaultSpeed)

    private fun advance(c: TraversalComponent, body: TraversalBody, dt: Float): TraversalEvent {
        val plan = c.plan ?: return finish(c, body, null, null)
        c.time = (c.time + dt * plan.rate).coerceAtMost(plan.duration)
        point.set(MotionWarp.sample(plan.path, c.time).position)
        if (c.time >= plan.duration) return finish(c, body, plan.landing, plan.exitVelocity)
        moveTo(c, body, point, dt)
        return TraversalEvent.MOVING
    }

    private fun grabbing(c: TraversalComponent, body: TraversalBody, dt: Float): TraversalEvent {
        val hold = c.hold ?: return finish(c, body, null, null)
        val path = c.path ?: return finish(c, body, null, null)
        c.time = (c.time + dt).coerceAtMost(path.duration)
        if (c.time >= path.duration) {
            rest(c, body, hold.feet(c.ledgeTuning, point))
            c.state = TraversalState.HANG
            c.path = null
            c.time = 0f
            return TraversalEvent.MOVING
        }
        moveTo(c, body, path.at(c.time), dt)
        return TraversalEvent.MOVING
    }

    /** Letting go plays the drop clip until the hands leave, then the body is dynamic, pushed off the wall. */
    private fun hanging(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float): TraversalEvent {
        val hold = c.hold ?: return finish(c, body, null, null)
        val tuning = c.ledgeTuning
        val push = -input.move.dot(hold.normal)
        val strafe = input.move.dot(hold.right)
        if (input.dropPressed || push <= -tuning.stickThreshold) {
            c.move = ClimbPlanner.drop(hold, clipOf(c, TraversalState.DROP.name, MoveClips.DROP), tuning, tuning.dropPush)
            c.state = TraversalState.DROP
            c.pose = ""
            c.time = 0f
            rest(c, body, hold.feet(tuning, point))
            return TraversalEvent.MOVING
        }
        if (input.jumpPressed || push >= tuning.stickThreshold) {
            val path = climbPath(c, hold, input)
            c.lastLedgeRefusal = if (path == null) LedgeRefusal.NO_ROOM else null
            c.refuse(TraversalState.CLIMB_UP, c.lastLedgeRefusal?.reason, input)
            if (path != null) {
                c.path = path
                c.state = TraversalState.CLIMB_UP
                c.time = 0f
                rest(c, body, hold.feet(tuning, point))
                return TraversalEvent.MOVING
            }
            if (input.jumpPressed) {
                rest(c, body, hold.feet(tuning, point))
                return TraversalEvent.REFUSED
            }
        }
        if (abs(strafe) >= tuning.stickThreshold) {
            val offset = LedgePlanner.shimmy(hold, strafe, tuning, dt)
            c.time = if (c.state == TraversalState.SHIMMY) c.time + abs(offset - hold.offset) else 0f
            hold.offset = offset
            c.state = TraversalState.SHIMMY
            c.pose = if (strafe < 0f) TraversalComponent.SHIMMY_LEFT else ""
        } else {
            c.state = TraversalState.HANG
            c.pose = ""
        }
        moveTo(c, body, hold.feet(tuning, Vector3f()), dt)
        return TraversalEvent.MOVING
    }

    private fun climbing(c: TraversalComponent, body: TraversalBody, dt: Float): TraversalEvent {
        val path = c.path ?: return finish(c, body, null, null)
        c.time = (c.time + dt).coerceAtMost(path.duration)
        if (c.time >= path.duration) return finish(c, body, path.end, ZERO)
        moveTo(c, body, path.at(c.time), dt)
        return TraversalEvent.MOVING
    }

    /** At its release the body is dynamic again with the move's exit speed. */
    private fun following(c: TraversalComponent, body: TraversalBody, dt: Float): TraversalEvent {
        val move = c.move ?: return finish(c, body, null, null)
        c.time = (c.time + dt).coerceAtMost(move.release)
        if (c.time >= move.release) return finish(c, body, move.at(move.release), move.exit)
        moveTo(c, body, move.at(c.time), dt)
        return TraversalEvent.MOVING
    }

    /**
     * The up clip's rise sets the pace; a ladder climbs down on its up clip backward. Reaching the ground ends the
     * climb. Where the wall ends under the hands it goes onto the top if there is room to stand; a pole's top has none.
     */
    private fun onWall(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float): TraversalEvent {
        val hold = c.climbHold ?: return finish(c, body, null, null)
        val tuning = c.climbTuning
        val pole = hold.kind == ClimbKind.POLE
        letGo(c, hold, input)?.let { return finish(c, body, hold.placed, it) }
        val rise = climbRise(c, hold, input, dt)
        if (rise == null) {
            holdStill(c, body, hold, dt)
            return TraversalEvent.MOVING
        }
        val next = Vector3f(hold.feet).add(0f, rise, 0f)
        if (rise < 0f) {
            val below = hold.feet.y - next.y + GROUND_REACH
            val ground = ClimbPlanner.groundUnder(hold.feet, below, queries, input.layerMask, input.exclude)
            if (ground != null && ground.y >= next.y - GROUND_REACH) {
                return finish(c, body, Vector3f(hold.feet.x, ground.y, hold.feet.z), ZERO)
            }
        } else if (!ClimbPlanner.wallAt(hold, next, tuning.handHeight, tuning, queries, input.layerMask, input.exclude)) {
            if (!pole) overTop(c, body, hold, next, input)
            if (c.state != TraversalState.CLIMB_UP) holdStill(c, body, hold, dt)
            return TraversalEvent.MOVING
        }
        val slides = c.pose == TraversalComponent.POLE_SLIDE
        hold.pole?.advance(rise, slides, dt)
        if (!slides) c.time += if (climbsBackward(hold, rise)) -dt else dt
        hold.feet.set(next)
        moveTo(c, body, hold.placed, dt)
        return TraversalEvent.MOVING
    }

    private fun holdStill(c: TraversalComponent, body: TraversalBody, hold: ClimbHold, dt: Float) {
        hold.pole?.advance(0f, sliding = false, dt)
        if (hold.pole == null) rest(c, body, Vector3f(hold.feet)) else moveTo(c, body, hold.placed, dt)
    }

    /** Onto the wall's top as a CLIMB_UP, when there is one with room to stand. */
    private fun overTop(c: TraversalComponent, body: TraversalBody, hold: ClimbHold, next: Vector3f, input: TraversalInput) {
        val edge = ClimbPlanner.topEdge(hold, next, c.climbTuning, queries, input.layerMask, input.exclude) ?: return
        val ledge = ClimbPlanner.holdAtTop(hold, edge, next, queries, input.layerMask, input.exclude)
        val path = climbPath(c, ledge, input)
        c.lastLedgeRefusal = if (path == null) LedgeRefusal.NO_ROOM else null
        c.refuse(TraversalState.CLIMB_UP, c.lastLedgeRefusal?.reason, input)
        if (path == null) return
        hold.feet.set(next)
        rest(c, body, Vector3f(next))
        c.hold = ledge
        c.path = path
        c.climbHold = null
        c.state = TraversalState.CLIMB_UP
        c.pose = ""
        c.time = 0f
    }

    /**
     * At the speed of the path, from its last place: a dynamic body has moved on since, and counting from where it is
     * would stop it every other frame.
     */
    internal fun moveTo(c: TraversalComponent, body: TraversalBody, to: Vector3f, dt: Float) {
        velocity.set(to).sub(c.placedFeet ?: body.feet).div(dt.coerceAtLeast(MIN_DT)).add(c.carrier.velocityAt(to))
        body.place(to, velocity)
    }

    internal fun rest(c: TraversalComponent, body: TraversalBody, at: Vector3f) =
        body.place(at, c.carrier.velocityAt(at))

    /** The body goes on at [exit], seen from the object it leaves. */
    internal fun finish(c: TraversalComponent, body: TraversalBody, at: Vector3f?, exit: Vector3f?): TraversalEvent {
        if (at != null && exit != null) body.place(Vector3f(at), c.carrier.velocityAt(at).add(exit))
        body.kinematic = false
        c.state = TraversalState.NONE
        c.plan = null
        c.hold = null
        c.path = null
        c.climbHold = null
        c.barHold = null
        c.sideRun = null
        c.move = null
        c.pose = ""
        c.time = 0f
        c.sensor?.reset()
        c.regrabIn = c.regrabDelay
        c.placedFeet = null
        c.carrier.hold(null)
        return TraversalEvent.FINISHED
    }

    private companion object {
        const val MIN_DT = 1e-4f
        /** Metres. */
        const val GROUND_REACH = 0.05f

        /** Seconds from the character's place to the climb's path. */
        const val CLIMB_JOIN = 0.25f

        /** Metres: a body this far from where its move put it last frame was moved by something else. */
        const val TELEPORT_DISTANCE = 1.5f

        /** Climbed facing them from the ground; the overhead kinds are caught in the air. */
        val FACING = setOf(ClimbKind.WALL, ClimbKind.LADDER, ClimbKind.POLE)

        /** Fresh each time: the body keeps what it is given. */
        val ZERO: Vector3f get() = Vector3f()
    }
}
