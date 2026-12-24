package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.AnimationVisibility
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.environment.WindField
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothDriver
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.physics3d.cloth.ClothSettings
import com.pafoid.skate.engine.physics3d.cloth.ClothSolver
import com.pafoid.skate.engine.physics3d.cloth.DEFAULT_CLOTH_FIXED_DT
import com.pafoid.skate.engine.physics3d.cloth.PlaneClothDriver
import com.pafoid.skate.engine.settings.GraphicsQuality
import org.joml.Matrix4f
import org.joml.Vector3f
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Steps every [ClothComponent] on the frame's final pose, so it runs after foot IK. The solver keeps its own fixed
 * step and interpolation. Wind comes from the scene's [EnvironmentComponent] at the time the foliage shader uses.
 * A cloth out of view or farther than its profile's simulate distance blends back to the animated pose over
 * [BLEND_SECONDS] and stops; graphics quality LOW halves the iterations and sub-steps. In edit mode a cloth shows its
 * animated pose unless [ClothComponent.simulateInEditor] is on. While the game is paused a cloth holds its shape, and
 * one put on meanwhile shows its animated pose. A replay simulates the cloth again on the replayed motion, at the
 * replay's own speed.
 */
class ClothSystem(
    private val visibility: AnimationVisibility? = null,
    private val quality: () -> GraphicsQuality = { ClothSettings.quality },
    private val gravity: () -> Vector3f? = { null },
    private val fixedDt: Float = DEFAULT_CLOTH_FIXED_DT,
) : System() {
    override val phase = SystemPhase.LATE_UPDATE
    override val runsInEditMode: Boolean get() = true
    override val runsWhilePaused: Boolean get() = true
    override val runsAfter = listOf(TransformSystem::class, FootIkSystem::class)

    private val cloths = query(ClothComponent::class, Transform::class)
    private val states = IdentityHashMap<ClothComponent, ClothState>()
    private val seen: MutableSet<ClothComponent> = Collections.newSetFromMap(IdentityHashMap())
    private val tmp = Vector3f()
    private val target = Vector3f()
    private val center = Vector3f()
    private val viewer = Vector3f()
    private val frame = Frame()
    private var replayTime = Double.NaN

    private class ClothState(
        val driver: ClothDriver,
        val solver: ClothSolver,
        val profile: ClothProfile,
        val ownDriver: Boolean,
        val width: Float,
        val height: Float,
    ) {
        var weight = 0f
        val offsets = FloatArray(driver.topology.particleCount * 3)
    }

    /** The solver of a cloth the last update saw: its topology, targets and body capsules. */
    fun solverOf(cloth: ClothComponent): ClothSolver? = states[cloth]?.solver

    /** Builds [cloth] again on the next update, with rest lengths from its object's scale then. */
    fun rebuild(cloth: ClothComponent) {
        states.remove(cloth)
    }

    override fun update(dt: Float) {
        frame.dt = elapsed(dt)
        frame.held = frame.dt == 0f && (scene.isPaused || scene.replay != null)
        visibility?.beginFrame()
        val env = scene.getComponent<EnvironmentComponent>()
        frame.wind = env?.wind()
        frame.time = env?.runtime?.renderTime() ?: Float.NaN
        frame.low = quality() == GraphicsQuality.LOW
        frame.gravity = gravity()
        seen.clear()
        cloths.forEach { go ->
            val cloth = go.getComponent<ClothComponent>()?.takeIf { it.enabled } ?: return@forEach
            val world = go.getComponent<Transform>()?.worldMatrix ?: return@forEach
            seen += cloth
            step(cloth, world, frame)
        }
        states.keys.retainAll(seen)
    }

    /** Seconds the motion the cloths follow has moved on: none while paused or while a replay stands still. */
    private fun elapsed(dt: Float): Float {
        val replay = scene.replay
        if (replay == null) {
            replayTime = Double.NaN
            return if (scene.isPaused) 0f else dt
        }
        val last = replayTime
        replayTime = replay.time
        return if (last.isNaN()) dt else abs(replayTime - last).toFloat()
    }

    private class Frame {
        var wind: WindField? = null
        var time = Float.NaN
        var low = false
        var gravity: Vector3f? = null
        var dt = 0f
        var held = false
    }

    private fun step(cloth: ClothComponent, world: Matrix4f, frame: Frame) {
        val known = states[cloth]
        val state = stateFor(cloth, world)
        if (frame.held && state === known) return
        if (!state.driver.pose(world, state.solver)) return
        when {
            frame.held || !scene.isRunning && !cloth.simulateInEditor -> {
                state.weight = 0f
                cloth.simulating = false
                blend(cloth, state)
            }
            inLod(state) -> simulate(cloth, state, frame)
            else -> {
                state.weight = max(0f, state.weight - frame.dt / BLEND_SECONDS)
                cloth.simulating = false
                blend(cloth, state)
            }
        }
        state.driver.apply(cloth.positions)
    }

    private fun simulate(cloth: ClothComponent, state: ClothState, frame: Frame) {
        val solver = state.solver
        if (!cloth.simulating) solver.reset()
        solver.wind = frame.wind
        if (!frame.time.isNaN()) solver.time = frame.time - frame.dt
        solver.lowQuality = frame.low
        frame.gravity?.let { solver.gravity.set(it) }
        solver.advance(frame.dt)
        state.weight = 1f
        cloth.simulating = true
        val out = cloth.positions
        for (i in 0 until solver.particleCount) {
            solver.renderPosition(i, tmp)
            solver.target(i, target)
            val o = i * 3
            out[o] = tmp.x; out[o + 1] = tmp.y; out[o + 2] = tmp.z
            state.offsets[o] = tmp.x - target.x
            state.offsets[o + 1] = tmp.y - target.y
            state.offsets[o + 2] = tmp.z - target.z
        }
    }

    private fun blend(cloth: ClothComponent, state: ClothState) {
        val w = state.weight
        val out = cloth.positions
        for (i in 0 until state.solver.particleCount) {
            state.solver.target(i, target)
            val o = i * 3
            out[o] = target.x + state.offsets[o] * w
            out[o + 1] = target.y + state.offsets[o + 1] * w
            out[o + 2] = target.z + state.offsets[o + 2] * w
        }
    }

    private fun inLod(state: ClothState): Boolean {
        val solver = state.solver
        val n = solver.particleCount
        center.zero()
        for (i in 0 until n) center.add(solver.target(i, target))
        center.div(n.toFloat())
        var extent = 0f
        for (i in 0 until n) extent = max(extent, solver.target(i, target).distanceSquared(center))
        extent = sqrt(extent)
        val radius = extent + state.profile.maxDistanceBottom.coerceIn(0f, extent)
        val vis = visibility ?: return true
        val eye = vis.viewerPosition(viewer)
        val near = eye == null || eye.distance(center) - radius <= state.profile.simulateDistance
        return near && vis.isVisible(center, radius)
    }

    private fun stateFor(cloth: ClothComponent, world: Matrix4f): ClothState {
        val existing = states[cloth]
        val driver = cloth.driver
        if (existing != null && existing.profile == cloth.profile && sameDriver(existing, cloth, driver)) {
            return existing
        }
        val profile = cloth.profile.copy()
        val built = driver ?: PlaneClothDriver(cloth.width, cloth.height, profile, world)
        val solver = ClothSolver(built.topology, profile, fixedDt)
        val state = ClothState(built, solver, profile, driver == null, cloth.width, cloth.height)
        states[cloth] = state
        cloth.positions = FloatArray(built.topology.particleCount * 3)
        cloth.simulating = false
        return state
    }

    private fun sameDriver(state: ClothState, cloth: ClothComponent, driver: ClothDriver?) = if (driver == null) {
        state.ownDriver && state.width == cloth.width && state.height == cloth.height
    } else {
        driver === state.driver
    }

    companion object {
        const val BLEND_SECONDS = 0.3f
    }
}
