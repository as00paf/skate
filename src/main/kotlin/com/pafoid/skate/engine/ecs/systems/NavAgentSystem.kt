package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavAgentMode
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.gameplay.navigation.Avoidance
import com.pafoid.skate.engine.gameplay.navigation.AvoidanceAgent
import com.pafoid.skate.engine.gameplay.navigation.NavAgentStatus
import com.pafoid.skate.engine.gameplay.navigation.NavDebugDraw
import com.pafoid.skate.engine.gameplay.navigation.NavGrid
import com.pafoid.skate.engine.gameplay.navigation.NavPath
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.reflect.KClass

/**
 * Moves every [NavAgentComponent] along the scene's navigation ([navigation]): asks for a path to its destination,
 * re-plans on its interval, when the destination moves or when the way to the next corner is blocked, follows the
 * corners, and steers round the other agents ([Avoidance]) without leaving the walkable floor.
 *
 * A CHARACTER agent drives its Input State through `driveAi` (world axes, sprint when it runs), before on-foot
 * movement reads it; a KINEMATIC agent is placed directly on the floor, facing where it goes. With [debugLines] it
 * draws every Navigation whose `debugDraw` is on (within [DEBUG_RADIUS] of [cameraPosition]) and every agent whose
 * `debugDraw` is on, in edit mode too.
 */
class NavAgentSystem(
    private val navigation: NavigationSystem,
    private val debugLines: DebugLines? = null,
    private val cameraPosition: ((Vector3f) -> Vector3f?)? = null,
) : System() {

    override val runsAfter: List<KClass<out System>> = listOf(NavigationSystem::class)
    override val runsBefore: List<KClass<out System>> = listOf(LocomotionSystem::class, CharacterMotionSystem::class)
    override val runsWhilePaused: Boolean get() = true

    private val agents = query(NavAgentComponent::class, Transform::class)
    private val navigations = query(NavigationComponent::class)
    private val scratch = Vector3f()

    private class Live(val go: GameObject, val agent: NavAgentComponent, val position: Vector3f) {
        lateinit var avoidance: AvoidanceAgent
    }

    override fun update(dt: Float) {
        val running = scene.isRunning && !scene.isPaused
        val live = agents.entities.mapNotNull { go ->
            val agent = go.getComponent<NavAgentComponent>()?.takeIf { it.enabled } ?: return@mapNotNull null
            Live(go, agent, positionOf(go))
        }
        live.forEach { it.avoidance = AvoidanceAgent(it.position, Vector3f(it.agent.state.velocity), it.agent.radius, it.agent.avoidancePriority) }
        if (running) live.forEach { step(it, live, dt) }
        draw(live)
    }

    private fun step(me: Live, all: List<Live>, dt: Float) {
        val agent = me.agent
        val state = agent.state
        val position = me.position
        if (agent.targetName.isNotEmpty()) {
            scene.findFirstByName(agent.targetName, exclude = me.go)?.let { target ->
                state.destination.set(positionOf(target))
                state.hasDestination = true
            }
        }
        if (!state.hasDestination) return halt(me, NavAgentStatus.IDLE)
        val grid = navigation.navigationAt(position)?.takeIf { it.inside(it.cellX(position.x), it.cellZ(position.z)) }
            ?: return halt(me, NavAgentStatus.NO_NAVIGATION)

        state.sinceRepath += dt
        state.pending?.takeIf { it.done }?.let { request ->
            state.path = request.path
            state.corner = if (request.path.points.size > 1) 1 else 0
            state.pending = null
        }
        val path = state.path
        val blocked = path != null && state.sinceRepath >= MIN_REPATH_INTERVAL && grid.spanAt(position) >= 0 &&
            !grid.raycast(position, path.points[state.corner.coerceAtMost(path.points.lastIndex)])
        val repath = state.pending == null && (
            path == null || blocked || state.sinceRepath >= agent.repathInterval ||
                state.destination.distance(state.plannedFor) > agent.repathDistance
            )
        if (repath) {
            state.pending = navigation.requestPath(position, state.destination)
            state.plannedFor.set(state.destination)
            state.sinceRepath = 0f
        }
        if (path == null) return halt(me, NavAgentStatus.PLANNING)
        if (path.points.isEmpty()) return halt(me, NavAgentStatus.UNREACHABLE)

        val points = path.points
        while (state.corner < points.lastIndex && flat(position, points[state.corner]) < CORNER_REACH) state.corner++
        agent.remainingDistance = remaining(position, path, state.corner)
        val last = state.corner == points.lastIndex
        if (last && flat(position, points.last()) <= agent.stoppingDistance) {
            return halt(me, if (path.partial) NavAgentStatus.UNREACHABLE else NavAgentStatus.ARRIVED)
        }
        agent.status = NavAgentStatus.MOVING

        val maxSpeed = maxSpeed(me)
        val preferred = Vector3f(points[state.corner]).sub(position).setComponent(1, 0f)
        if (preferred.lengthSquared() > 1e-8f) preferred.normalize(maxSpeed)
        val neighbors = all.filter { it !== me && flat(it.position, position) <= agent.neighborDistance }.map { it.avoidance }
        val onFloor = grid.spanAt(position) >= 0
        val velocity = Avoidance.choose(
            me.avoidance, preferred, maxSpeed, neighbors, agent.avoidanceTime,
            speeds = if (agent.mode == NavAgentMode.KINEMATIC) KINEMATIC_SPEEDS else CHARACTER_SPEEDS,
            allowed = { v -> !onFloor || grid.raycast(position, scratch.set(position).fma(LOOKAHEAD, v)) },
        )
        state.velocity.set(velocity)
        when (agent.mode) {
            NavAgentMode.CHARACTER -> drive(me, velocity, maxSpeed)
            NavAgentMode.KINEMATIC -> move(me, grid, velocity, dt)
        }
    }

    private fun halt(me: Live, status: NavAgentStatus) {
        me.agent.status = status
        me.agent.state.velocity.zero()
        if (status == NavAgentStatus.IDLE || status == NavAgentStatus.NO_NAVIGATION) me.agent.remainingDistance = 0f
        if (me.agent.mode == NavAgentMode.CHARACTER) me.go.getComponent<InputStateComponent>()?.driveAi(0f, 0f)
        else CharacterBodies.of(me.go)?.let { body -> CharacterBodies.place(body, me.position, null, Vector3f()) }
    }

    private fun drive(me: Live, velocity: Vector3f, maxSpeed: Float) {
        val input = me.go.getComponent<InputStateComponent>() ?: return
        if (maxSpeed <= 0f || velocity.lengthSquared() < 1e-6f) input.driveAi(0f, 0f)
        else input.driveAi(velocity.x / maxSpeed, velocity.z / maxSpeed, sprint = me.agent.run)
    }

    private fun move(me: Live, grid: NavGrid, velocity: Vector3f, dt: Float) {
        val from = me.position
        val to = Vector3f(from).fma(dt, velocity)
        val start = grid.spanAt(from)
        if (start >= 0) {
            val end = grid.walkLine(start, from.x, from.z, to.x, to.z)
            if (end < 0) return
            to.y = grid.spanHeight(end)
        }
        val rotation = if (velocity.lengthSquared() > 1e-6f) Quaternionf().rotationY(atan2(velocity.x, velocity.z)) else null
        val body = CharacterBodies.of(me.go)
        if (body != null) {
            CharacterBodies.place(body, to, rotation, velocity)
        } else {
            val transform = me.go.getComponent<Transform>() ?: return
            transform.translation.set(to)
            if (rotation != null) transform.rotation.y = Math.toDegrees(atan2(velocity.x, velocity.z).toDouble()).toFloat()
        }
    }

    private fun maxSpeed(me: Live): Float = when (me.agent.mode) {
        NavAgentMode.KINEMATIC -> me.agent.speed
        NavAgentMode.CHARACTER -> me.go.getComponent<LocomotionComponent>()?.let { if (me.agent.run) it.runSpeed else it.walkSpeed } ?: me.agent.speed
    }

    /** Feet of [go]'s body when it has one in the world, else its transform's world position. */
    private fun positionOf(go: GameObject): Vector3f {
        val body = CharacterBodies.of(go)?.takeIf { CharacterBodies.inWorld(it) }
        if (body != null) return CharacterBodies.feet(body, go.getComponent<GroundStateComponent>()?.footOffset ?: 0f)
        val transform = go.getComponent<Transform>() ?: return Vector3f()
        // A top-level object's translation is its world position now; the world matrix waits for TransformSystem.
        return if (go.parent == null || go.parent is Scene) Vector3f(transform.translation) else transform.worldMatrix.getTranslation(Vector3f())
    }

    private fun draw(live: List<Live>) {
        val lines = debugLines ?: return
        navigations.forEach { go ->
            val nav = go.getComponent<NavigationComponent>()?.takeIf { it.enabled && it.debugDraw } ?: return@forEach
            val grid = nav.grid ?: return@forEach
            val center = cameraPosition?.invoke(Vector3f()) ?: positionOfNavigation(go)
            NavDebugDraw.grid(grid, center, DEBUG_RADIUS, lines)
        }
        live.filter { it.agent.debugDraw }.forEach {
            NavDebugDraw.agent(it.position, it.agent.radius, it.agent.state.path, it.agent.state.corner, it.agent.state.velocity, lines)
        }
    }

    private fun positionOfNavigation(go: GameObject) = go.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f()

    private fun flat(a: Vector3f, b: Vector3f): Float {
        val dx = a.x - b.x
        val dz = a.z - b.z
        return sqrt(dx * dx + dz * dz)
    }

    private fun remaining(position: Vector3f, path: NavPath, corner: Int): Float {
        val points = path.points
        var d = flat(position, points[corner])
        for (i in corner until points.lastIndex) d += points[i].distance(points[i + 1])
        return d
    }
}

/** Debug lines of the walkable floor are drawn this far round the camera (m). */
const val DEBUG_RADIUS = 30f

/** An intermediate corner counts as reached this close (m, on X/Z). */
private const val CORNER_REACH = 0.3f

/** The way ahead is checked this many seconds of the chosen velocity ahead. */
private const val LOOKAHEAD = 0.4f

/** A blocked way to the next corner re-plans at most this often (s). */
private const val MIN_REPATH_INTERVAL = 0.25f

private val CHARACTER_SPEEDS = floatArrayOf(1f)
private val KINEMATIC_SPEEDS = floatArrayOf(1f, 0.5f)
