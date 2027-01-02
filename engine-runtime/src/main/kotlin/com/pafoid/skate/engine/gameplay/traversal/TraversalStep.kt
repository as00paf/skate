package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IkProbes
import com.pafoid.skate.engine.physics3d.LedgeSearch
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector2f
import org.joml.Vector3f
import kotlin.math.cos

enum class TraversalState {
    NONE, VAULT, GRAB, HANG, SHIMMY, CLIMB_UP, DROP, STEP_UP, WALL_CLIMB, LADDER, WALL_RUN,
    POLE, BARS, SWING, WALL_RUN_SIDE, JUMP_BACK, HOP, GET_DOWN,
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

    /** m/s. */
    val velocity: Vector3f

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
    /** As the player holds it, whichever way the camera looks. */
    val stick: Vector2f = Vector2f(move.x, move.z),
)

/**
 * All state is in the [TraversalComponent]. A move follows the object it is played on when that moves or turns, and who
 * lets go keeps its speed. Each frame on the ground and not in a move, the sensor reads ahead:
 *
 * - a VAULT starts on a jump press or, with `autoVault`, at `autoVaultSpeed`; it leaves with the run-up's speed. Too
 *   close to the box for its clip, a jump press climbs onto the box instead (CLIMB_UP);
 * - a LEDGE is grabbed on a jump press, then HANGs kinematic on the edge. The stick sideways SHIMMIES, the jump or the
 *   stick toward the wall climbs up when there is room on the top, crouch or the stick away DROPs, jump with the stick
 *   away JUMPs BACK; with another ledge in reach above, or beside with the stick that way, jump HOPs to it;
 * - a fresh crouch press at an edge with nothing to stand on under it GETs DOWN onto it, or onto the ladder or climbable
 *   wall under it, below `getDown.maxSpeed`;
 * - a low step STEPs UP; a jump at a ledge at `wallRunSpeed` runs up the wall; a jump at a climbable wall or ladder
 *   climbs it (toward goes up, away down until the ground, sideways along a wall to its end, crouch lets go, jump JUMPs BACK once `jumpBack.grace` is
 *   over, the top is climbed onto when there is room); a POLE likewise, but crouch slides down it and jump leaps off;
 * - in the air, with `wallRun`, a wall beside the body near parallel to the run is run along (WALL_RUN_SIDE) until
 *   it ends, the run's time is up or the ground; jump kicks off it, crouch drops;
 * - in the air, with `climb`, a pole ahead, monkey BARS above or a SWING bar is caught; with `airGrab`, a ledge ahead.
 *   On BARS the stick moves the hands along, over gaps and off their end onto a floor, crouch or jump lets go. On a SWING the stick pumps, jump lets go with the
 *   swing's speed, crouch drops. What he let go of is not caught again under
 *   `regrabDelay`.
 */
class TraversalStep(internal val queries: ScenePhysicsQueries) {

    private val probes = IkProbes(queries)
    private val velocity = Vector3f()

    /** A body moved away from the move (a teleport) ends it. */
    fun update(c: TraversalComponent, body: TraversalBody, sampled: TraversalInput, dt: Float): TraversalEvent {
        val input = c.withoutHeldKeys(c.withoutHeldStick(sampled))
        c.regrabIn = (c.regrabIn - dt).coerceAtLeast(0f)
        c.refusal = null
        c.presses.note(c.state, input, c.pressMemory, dt)
        val placed = c.placedFeet
        if (c.active && placed != null && placed.distance(body.feet) > TELEPORT_DISTANCE) return finish(c, body, null, null)
        c.follow(body, dt)
        val event = if (c.active) moving(c, body, input, dt) else starting(c, body, input, dt)
        c.placedFeet = if (c.active) Vector3f(body.feet) else null
        c.carrier.hold(c.obstacle)
        return event
    }

    private fun moving(c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float) = when (c.state) {
        TraversalState.VAULT -> advance(c, body, dt)
        TraversalState.GRAB, TraversalState.HOP -> grabbing(c, body, input, dt)
        TraversalState.HANG, TraversalState.SHIMMY -> hanging(c, body, input, dt)
        TraversalState.CLIMB_UP -> climbing(c, body, input, dt)
        TraversalState.DROP -> dropping(c, body, input, dt)
        TraversalState.STEP_UP, TraversalState.WALL_RUN -> following(c, body, input, dt)
        TraversalState.JUMP_BACK -> jumpingBack(c, body, input, dt)
        TraversalState.GET_DOWN -> gettingDown(c, body, input, dt)
        TraversalState.WALL_CLIMB, TraversalState.LADDER, TraversalState.POLE -> onWall(c, body, input, dt)
        TraversalState.BARS, TraversalState.SWING, TraversalState.WALL_RUN_SIDE -> airHold(c, body, input, dt)
        TraversalState.NONE -> TraversalEvent.NONE
    }

    /** A move that starts already moves the body in its first frame, or he would stand still for it. */
    internal fun starting(
        c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
    ): TraversalEvent {
        val from = Vector3f(body.feet)
        val jumpYaw = c.jump?.yaw(c.time)
        val event = idle(c, body, input)
        if (event != TraversalEvent.STARTED) return event
        c.presses.clear()
        c.refusal = null
        c.jump = null
        c.placedFeet = from
        c.carrier.hold(c.obstacle)
        val speed = Vector3f(body.velocity).sub(c.carrier.velocityAt(from))
        val facing = c.facing
        val turn = c.descent?.turn
            ?: if (jumpYaw == null || facing == null) 0f else MotionMath.wrapAngle(jumpYaw - facing)
        val start = startOf(c) ?: from.takeIf { turn != 0f }
        c.approach = start?.let { Approach(it, from, speed, turn) }
        moving(c, body, input.copy(jumpPressed = false, dropPressed = false), dt)
        return if (c.active) TraversalEvent.STARTED else TraversalEvent.FINISHED
    }

    /** Where the move begins; null when it goes on from wherever the body is. */
    private fun startOf(c: TraversalComponent): Vector3f? = when (c.state) {
        TraversalState.VAULT -> c.plan?.path?.first()?.position
        TraversalState.GRAB, TraversalState.CLIMB_UP -> c.path?.at(0f)
        TraversalState.STEP_UP, TraversalState.WALL_RUN -> c.move?.at(0f)
        TraversalState.GET_DOWN -> c.move?.at(c.time)
        TraversalState.WALL_CLIMB, TraversalState.LADDER, TraversalState.POLE -> c.climbHold?.feet?.let(::Vector3f)
        TraversalState.BARS, TraversalState.SWING -> c.barHold?.feet(c.overheadTuning.handReach)
        else -> null
    }

    /** A run-up looks for the ledge farther than a grab. If it is refused, a ledge in reach is grabbed as usual. */
    private fun idle(c: TraversalComponent, body: TraversalBody, input: TraversalInput): TraversalEvent {
        val sensor = c.sensor ?: TraversalSensor(probes, c.bands.sanitized()).also { c.sensor = it }
        sensor.bands = c.bands.sanitized()
        sensor.speed = input.speed
        if (!(c.vault || c.ledge || c.stepUp || c.wallRun || c.climb)) return TraversalEvent.NONE
        if (!input.grounded) return airborne(c, body, input, sensor)
        if (startGetDown(c, body, input)) return TraversalEvent.STARTED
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
            reading?.move == TraversalMove.VAULT && c.vault && wants(c, input) -> startVault(c, body, input, reading)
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

    /** He jumps back onto edges as low as his chest: from there he hangs down. */
    private fun airborne(
        c: TraversalComponent, body: TraversalBody, input: TraversalInput, sensor: TraversalSensor,
    ): TraversalEvent {
        val caught = caughtInAir(c, body, input)
        val grabs = caught == null && c.ledge && c.airGrab
        return if (grabs) edgeInAir(c, body, input, sensor) else caught ?: TraversalEvent.NONE
    }

    private fun edgeInAir(
        c: TraversalComponent, body: TraversalBody, input: TraversalInput, sensor: TraversalSensor,
    ): TraversalEvent {
        val stands = sensor.bands.vaultMaxHeight
        if (c.jump != null) sensor.bands = sensor.bands.copy(vaultMaxHeight = minOf(stands, CHEST)).sanitized()
        val reading = sensor.sense(body.feet, input.forward, layerMask = input.layerMask, exclude = input.exclude)
        c.lastReading = sensor.lastReading
        if (reading?.move != TraversalMove.LEDGE) return TraversalEvent.NONE
        val floor = floorUnder(c, body.feet, input)
        val left = c.justLeft(reading.gameObject, reading.edge, reading.wallNormal)
        val catches = reading.edge.y - floor > stands && !left
        return if (catches) startGrab(c, body, input, reading, floor) else TraversalEvent.NONE
    }

    /** [normal] points away from the face, toward the character. */
    internal fun towards(input: TraversalInput, normal: Vector3f, c: TraversalComponent): Boolean =
        -input.move.dot(normal) >= c.ledgeTuning.stickThreshold

    /** From `wallRunMinHeight` to the ledge band's top within `wallRunReach`, within the sensor's yaw band. */
    private fun wallRunEdge(c: TraversalComponent, feet: Vector3f, input: TraversalInput, bands: TraversalBands): TraversalResult? {
        val tuning = c.climbTuning
        if (tuning.wallRunMinHeight >= bands.ledgeMaxHeight) return null
        val search = LedgeSearch(reach = tuning.wallRunReach, minHeight = tuning.wallRunMinHeight, maxHeight = bands.ledgeMaxHeight)
        val edge = probes.findLedge(feet, input.forward, IkProbes.UP, search, input.layerMask, input.exclude)
            ?.takeIf { OverheadPlanner.overheadOf(it.gameObject) == null } ?: return null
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
            ?: clipNamed(c, c.standInFor(c.poseName), TraversalPose.loops(c.state))

    /** What the Animator is asked for: the pose's clip, or its stand-in while it has none. */
    internal fun shownName(c: TraversalComponent): String? {
        val standIn = c.standInFor(c.poseName)?.takeIf { clipFor(c, c.poseName, loop = false) == null }
        return standIn ?: c.animationOf(c.poseName)
    }

    internal fun clipFor(c: TraversalComponent, key: String, loop: Boolean): MoveClip? =
        clipNamed(c, c.animationOf(key), loop)

    private fun clipNamed(c: TraversalComponent, name: String?, loop: Boolean): MoveClip? {
        if (name == null) return null
        return c.clipCache[name] ?: c.clipSource?.clip(name, loop)?.also { c.clipCache[name] = it }
    }

    /** On the clip's path when it reaches the top. Null when there is no room to stand there. */
    internal fun climbPath(
        c: TraversalComponent, hold: LedgeHold, input: TraversalInput, low: Boolean = false,
    ): MovePath? {
        val built = LedgePlanner.climb(hold, c.ledgeTuning, queries, input.layerMask, input.exclude) ?: return null
        val clip = clipFor(c, TraversalState.CLIMB_UP.name, loop = false)
        val limits = c.climbTuning.limits
        val onClip = clip?.let { LedgePlanner.climbOn(it, hold, built, limits, c.ledgeTuning, low) }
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
        val hold = when (found.kind) {
            ClimbKind.POLE -> ClimbPlanner.ontoPole(found, c.climbTuning, probeOf(input))
            else -> ontoFace(found, c.climbTuning, probeOf(input))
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
        return TraversalEvent.STARTED
    }

    private fun startVault(c: TraversalComponent, body: TraversalBody, input: TraversalInput, reading: TraversalResult): TraversalEvent {
        val run = VaultRun(body.feet, input.speed)
        val clip = clipFor(c, TraversalState.VAULT.name, loop = false)
        val result = VaultPlanner.plan(run, reading, c.vaultTuning, clip, probeOf(input))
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

    private fun startGrab(
        c: TraversalComponent, body: TraversalBody, input: TraversalInput, reading: TraversalResult,
        floor: Float = body.feet.y,
    ): TraversalEvent {
        val grab = LedgePlanner.grab(body.feet, reading, c.ledgeTuning, queries, input.layerMask, input.exclude, floor)
        c.lastLedgeRefusal = grab.refusal
        c.refuse(TraversalState.GRAB, grab.refusal?.reason, input)
        val hold = grab.hold ?: return TraversalEvent.REFUSED
        c.hold = hold
        c.path = grab.path
        c.catches = caughtIn(c, hold, input)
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
        val left = plan.duration - c.time
        if (dt >= left) return finish(c, body, plan.landing, plan.exitVelocity, left)
        c.time += dt
        moveTo(c, body, MotionWarp.sample(plan.path, c.time).position, dt)
        return TraversalEvent.MOVING
    }

    /** A grab or a hop: he hangs at the end of its path. */
    internal fun grabbing(
        c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
    ): TraversalEvent {
        val hold = c.hold
        val path = c.path
        if (hold == null || path == null) return finish(c, body, null, null)
        c.time = (c.time + dt).coerceAtMost(path.duration)
        val caught = c.time >= path.duration
        moveTo(c, body, if (caught) hold.feet(c.ledgeTuning) else path.at(c.time), dt)
        if (caught) {
            c.state = TraversalState.HANG
            c.path = null
            c.hopping = null
            c.pose = ""
            c.time = 0f
            brace(c, hold, input)
            val early = c.presses.recall(input)
            if (early != input) hanging(c, body, early, dt)
        }
        return TraversalEvent.MOVING
    }

    private fun climbing(
        c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
    ): TraversalEvent {
        val path = c.path ?: return finish(c, body, null, null)
        val early = leavesEarly(c, input, path.free)
        if (!early) c.time = (c.time + dt).coerceAtMost(path.duration)
        return when {
            early -> leave(c, body, path.points, ZERO)
            c.time >= path.duration -> finish(c, body, path.end, ZERO)
            else -> TraversalEvent.MOVING.also { moveTo(c, body, path.at(c.time), dt) }
        }
    }

    /** At its release the body is dynamic again with the move's exit speed. */
    internal fun following(
        c: TraversalComponent, body: TraversalBody, input: TraversalInput, dt: Float,
    ): TraversalEvent {
        val move = c.move ?: return finish(c, body, null, null)
        val left = move.release - c.time
        return when {
            leavesEarly(c, input, move.free) -> leave(c, body, move.path, move.exit)
            dt >= left -> finish(c, body, move.at(move.release), move.exit, left)
            else -> {
                c.time += dt
                moveTo(c, body, move.at(c.time), dt)
                TraversalEvent.MOVING
            }
        }
    }

    /**
     * At the speed of the path, from its last place: a dynamic body has moved on since, and counting from where it is
     * would stop it every other frame. Beside the path while the [Approach] lasts.
     */
    internal fun moveTo(c: TraversalComponent, body: TraversalBody, to: Vector3f, dt: Float) {
        val at = Vector3f(to)
        c.approach?.let { approach ->
            at.add(approach.advance(to, dt))
            if (approach.turn != 0f) c.facing?.let { body.face(it + approach.turn) }
        }
        velocity.set(at).sub(c.placedFeet ?: body.feet).div(dt.coerceAtLeast(MIN_DT)).add(c.carrier.velocityAt(at))
        body.place(at, velocity)
    }

    /**
     * The body goes on at [exit], seen from the object it leaves. Physics moves it on in this same frame, all of it:
     * [left] is how much of it the move still needed to come to [at], so he starts that much before it.
     */
    internal fun finish(
        c: TraversalComponent, body: TraversalBody, at: Vector3f?, exit: Vector3f?, left: Float = 0f,
    ): TraversalEvent {
        release(c, body, at, exit, left)
        c.state = TraversalState.NONE
        c.jump = null
        c.pose = ""
        c.time = 0f
        c.sensor?.reset()
        c.placedFeet = null
        c.exit = exit?.let(::Vector3f)
        return TraversalEvent.FINISHED
    }

    /** He holds nothing any more, and physics moves him. */
    internal fun release(c: TraversalComponent, body: TraversalBody, at: Vector3f?, exit: Vector3f?, left: Float) {
        val flies = c.jump != null && c.move == null
        body.kinematic = false
        if (at != null && exit != null) body.place(Vector3f(at).fma(-left, exit), c.carrier.velocityAt(at).add(exit))
        if (!flies) c.lettingGo()
        c.plan = null
        c.hold = null
        c.keptWay = null
        c.behindCorner = false
        c.path = null
        c.hopping = null
        c.descent = null
        c.heldKeys = null
        c.climbHold = null
        c.barHold = null
        c.sideRun = null
        c.move = null
        c.approach = null
        c.grips = emptyList()
        c.catches = null
        c.carrier.hold(null)
    }

    internal companion object {
        private const val MIN_DT = 1e-4f

        /** Metres over the feet: the lowest edge he catches out of a jump back. */
        private const val CHEST = 0.8f

        /** Seconds from the character's place to the climb's path. */
        const val CLIMB_JOIN = 0.25f

        /** Metres: a body this far from where its move put it last frame was moved by something else. */
        private const val TELEPORT_DISTANCE = 1.5f

        /** Climbed facing them from the ground; the overhead kinds are caught in the air. */
        private val FACING = setOf(ClimbKind.WALL, ClimbKind.LADDER, ClimbKind.POLE)

        /** Fresh each time: the body keeps what it is given. */
        private val ZERO: Vector3f get() = Vector3f()
    }
}
