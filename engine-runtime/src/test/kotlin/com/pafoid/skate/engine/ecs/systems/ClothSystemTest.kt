package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.AnimationVisibility
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.environment.WindField
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothDriver
import com.pafoid.skate.engine.physics3d.cloth.ClothSolver
import com.pafoid.skate.engine.physics3d.cloth.ClothTopology
import com.pafoid.skate.engine.physics3d.cloth.PlaneClothDriver
import com.pafoid.skate.engine.settings.GraphicsQuality
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ClothSystemTest {

    private class FakeVisibility : AnimationVisibility {
        var visible = true
        var eye: Vector3f? = null
        var frames = 0

        override fun beginFrame() {
            frames++
        }

        override fun isVisible(center: Vector3f, radius: Float) = visible
        override fun viewerPosition(out: Vector3f): Vector3f? = eye?.let { out.set(it) }
    }

    private val dt = 1f / 60f
    private val scene = Scene("cloth").apply { isRunning = true }
    private val visibility = FakeVisibility()
    private var quality = GraphicsQuality.HIGH
    private val system = ClothSystem(visibility, quality = { quality }).also { it.init(scene) }

    private fun cloth(world: Matrix4f, configure: ClothComponent.() -> Unit = {}): Pair<GameObject, ClothComponent> {
        val cloth = ClothComponent().apply(configure)
        val go = GameObject("flag")
        go.addComponent(Transform().also { it.worldMatrix.set(world) })
        go.addComponent(cloth)
        scene.addChild(go)
        return go to cloth
    }

    private fun horizontal() = Matrix4f().translation(0f, 2f, 0f).rotateX((PI / 2).toFloat())

    private fun solver(cloth: ClothComponent) = requireNotNull(system.solverOf(cloth)) { "no solver" }

    private fun run(frames: Int, step: Float = dt) = repeat(frames) { system.update(step) }

    private fun bottomRowMeanY(cloth: ClothComponent): Float {
        val p = cloth.profile
        val start = (p.rows - 1) * p.columns
        return (start until p.rows * p.columns).map { cloth.positions[it * 3 + 1] }.average().toFloat()
    }

    private fun bottomRowDisplacement(cloth: ClothComponent, rest: FloatArray, dir: Vector3f): Float {
        val p = cloth.profile
        val start = (p.rows - 1) * p.columns
        return (start until p.rows * p.columns).map { i ->
            val o = i * 3
            (cloth.positions[o] - rest[o]) * dir.x + (cloth.positions[o + 1] - rest[o + 1]) * dir.y +
                (cloth.positions[o + 2] - rest[o + 2]) * dir.z
        }.average().toFloat()
    }

    @Test
    fun order_RunsInLateUpdateAfterFootIkAndTransforms() {
        assertEquals(SystemPhase.LATE_UPDATE, system.phase)
        val systems = listOf(ClothSystem(), FootIkSystem(mockk(relaxed = true)), TransformSystem())
        val order = SystemOrdering.resolve(systems)
        assertTrue(order.last() is ClothSystem, "cloth after ${order.map { it.javaClass.simpleName }}")
    }

    @Test
    fun editMode_ShowsTheRestPoseWithoutSimulating() {
        assertTrue(system.runsInEditMode)
        scene.isRunning = false
        val (_, cloth) = cloth(horizontal())
        run(60)
        assertFalse(cloth.simulating)
        assertEquals(2f, bottomRowMeanY(cloth), 1e-4f)
    }

    @Test
    fun editMode_SimulateInEditorRunsTheCloth() {
        scene.isRunning = false
        val (_, cloth) = cloth(horizontal()) { simulateInEditor = true }
        run(60)
        assertTrue(cloth.simulating)
        assertTrue(bottomRowMeanY(cloth) < 1.7f, "bottom row at ${bottomRowMeanY(cloth)}")
    }

    @Test
    fun play_GravityPullsAHorizontalFlagDownAndThePinnedEdgeStays() {
        val (_, cloth) = cloth(horizontal())
        run(60)
        assertTrue(cloth.simulating)
        assertTrue(bottomRowMeanY(cloth) < 1.7f, "bottom row at ${bottomRowMeanY(cloth)}")
        for (c in 0 until cloth.profile.columns) assertEquals(2f, cloth.positions[c * 3 + 1], 1e-5f)
    }

    @Test
    fun play_PinnedEdgeFollowsTheObjectExactly() {
        val (go, cloth) = cloth(Matrix4f().translation(0f, 2f, 0f))
        run(10)
        requireNotNull(go.getComponent<Transform>()).worldMatrix.translation(3f, 2f, 0f)
        system.update(dt)
        val driverLeft = -cloth.width / 2f + 3f
        assertEquals(driverLeft, cloth.positions[0], 1e-5f)
        assertEquals(2f, cloth.positions[1], 1e-5f)
    }

    @Test
    fun wind_ComesFromTheSceneEnvironment() {
        val speed = 8f
        val dir = Vector3f()
        val heading = listOf(0f, 90f).maxBy { abs(WindField().set(it, speed, 0f, 0f, 0f).sample(0f, 0f, 0f, dir).z) }
        WindField().set(heading, speed, 0f, 0f, 0f).sample(0f, 0f, 0f, dir).normalize()
        val (_, still) = cloth(Matrix4f().translation(0f, 2f, 0f))
        run(90)
        val rest = PlaneClothDriver(still.width, still.height, still.profile, Matrix4f().translation(0f, 2f, 0f))
            .topology.rest
        assertEquals(0f, bottomRowDisplacement(still, rest, dir), 1e-3f)

        scene.addComponent(
            EnvironmentComponent().apply {
                windDirection = heading; windSpeed = speed; windGustStrength = 0f; windTurbulence = 0f
            },
        )
        run(90)
        val blown = bottomRowDisplacement(still, rest, dir)
        assertTrue(blown > 0.15f, "bottom row moved $blown m down the wind")
    }

    @Test
    fun lod_OutOfViewBlendsBackToTheAnimatedPoseAndStops() {
        val (_, cloth) = cloth(horizontal())
        run(60)
        val sag = bottomRowMeanY(cloth) - 2f
        val solver = solver(cloth)
        val frozen = solver.position(cloth.positions.size / 3 - 1, Vector3f())

        visibility.visible = false
        system.update(ClothSystem.BLEND_SECONDS / 2f)
        assertFalse(cloth.simulating)
        assertEquals(2f + sag / 2f, bottomRowMeanY(cloth), 1e-3f)

        system.update(ClothSystem.BLEND_SECONDS)
        assertEquals(2f, bottomRowMeanY(cloth), 1e-5f)
        run(10)
        assertEquals(frozen, solver.position(cloth.positions.size / 3 - 1, Vector3f()))
    }

    @Test
    fun lod_FartherThanTheSimulateDistanceStopsAndComingBackResets() {
        val (_, cloth) = cloth(horizontal())
        visibility.eye = Vector3f(0f, 2f, cloth.profile.simulateDistance + 10f)
        run(30)
        assertFalse(cloth.simulating)
        assertEquals(2f, bottomRowMeanY(cloth), 1e-5f)

        val solver = solver(cloth)
        val resets = solver.resetCount
        visibility.eye = Vector3f(0f, 2f, 5f)
        run(30)
        assertTrue(cloth.simulating)
        assertEquals(resets + 1, solver.resetCount)
        assertTrue(bottomRowMeanY(cloth) < 1.9f)
        assertEquals(60, visibility.frames)
    }

    @Test
    fun quality_LowHalvesTheSolverWork() {
        val (_, cloth) = cloth(horizontal())
        system.update(dt)
        assertFalse(solver(cloth).lowQuality)
        quality = GraphicsQuality.LOW
        system.update(dt)
        assertTrue(solver(cloth).lowQuality)
    }

    @Test
    fun pause_FreezesTheCloth() {
        val (_, cloth) = cloth(horizontal())
        run(20)
        val before = cloth.positions.copyOf()
        scene.isPaused = true
        run(20)
        assertTrue(before.contentEquals(cloth.positions))
        scene.isPaused = false
        run(1)
        assertFalse(before.contentEquals(cloth.positions))
    }

    @Test
    fun profile_ChangingTheGridRebuildsTheSolver() {
        val (_, cloth) = cloth(horizontal())
        run(2)
        val first = system.solverOf(cloth)
        run(2)
        assertSame(first, system.solverOf(cloth))
        cloth.profile.rows = 7
        run(1)
        assertNotSame(first, system.solverOf(cloth))
        assertEquals(7 * cloth.profile.columns * 3, cloth.positions.size)
    }

    @Test
    fun driver_AnEquipmentDriverReplacesThePlaneAndGetsTheResult() {
        val plane = PlaneClothDriver(1f, 1f, ClothComponent.flagProfile(), Matrix4f().translation(0f, 2f, 0f))
        val driver = object : ClothDriver {
            override val topology: ClothTopology = plane.topology
            var posed = true
            var applied = 0

            override fun pose(world: Matrix4f, solver: ClothSolver) = posed && plane.pose(world, solver)
            override fun apply(positions: FloatArray) {
                applied++
            }
        }
        val (_, cloth) = cloth(Matrix4f().translation(0f, 2f, 0f)) { this.driver = driver }
        run(3)
        assertEquals(3, driver.applied)
        assertEquals(plane.topology.particleCount * 3, cloth.positions.size)
        driver.posed = false
        run(3)
        assertEquals(3, driver.applied)
    }

    @Test
    fun removed_ForgetsTheCloth() {
        val (go, cloth) = cloth(horizontal())
        run(1)
        scene.removeChild(go)
        run(1)
        assertEquals(null, system.solverOf(cloth))
    }
}
