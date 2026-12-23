package com.pafoid.skate.engine.physics3d.cloth

import com.pafoid.skate.engine.environment.WindField
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

class ClothSolverTest {
    private val spacing = 0.1f

    private fun verticalStrip(rows: Int, columns: Int) = FloatArray(rows * columns * 3).also { p ->
        for (r in 0 until rows) for (c in 0 until columns) {
            val o = (r * columns + c) * 3
            p[o] = 0f; p[o + 1] = -r * spacing; p[o + 2] = (c - (columns - 1) / 2f) * spacing
        }
    }

    private fun horizontalStrip(rows: Int, columns: Int) = FloatArray(rows * columns * 3).also { p ->
        for (r in 0 until rows) for (c in 0 until columns) {
            val o = (r * columns + c) * 3
            p[o] = r * spacing; p[o + 1] = 0f; p[o + 2] = c * spacing
        }
    }

    private fun profile() =
        ClothProfile(shape = ClothShape.PLANE, maxDistanceTop = 100f, maxDistanceBottom = 100f, inertiaScale = 1f)

    private fun restOf(rest: FloatArray, i: Int, out: Vector3f, dx: Float = 0f) =
        out.set(rest[i * 3] + dx, rest[i * 3 + 1], rest[i * 3 + 2])

    private fun solver(rows: Int, columns: Int, positions: FloatArray, profile: ClothProfile) =
        ClothSolver(clothGrid(rows, columns, positions, profile), profile)

    private fun ClothSolver.run(seconds: Float, dt: Float = 1f / 60f, beforeFrame: (Float) -> Unit = {}) {
        val frames = Math.round(seconds / dt)
        var t = 0f
        beforeFrame(t)
        advance(0f)
        repeat(frames) {
            t += dt
            beforeFrame(t)
            advance(dt)
        }
    }

    private fun ClothSolver.moveTargets(rest: FloatArray, dx: Float, dy: Float, dz: Float) {
        for (i in 0 until particleCount) setTarget(i, rest[i * 3] + dx, rest[i * 3 + 1] + dy, rest[i * 3 + 2] + dz)
    }

    private fun dist(a: Vector3f, b: Vector3f) = a.distance(b)

    @Test
    fun pinnedStrip_hangsStraightDownAtItsRestLength() {
        val rows = 6
        val s = solver(rows, 2, horizontalStrip(rows, 2), profile().copy(drag = 0f, lift = 0f))
        s.run(6f)
        val p = Vector3f()
        val q = Vector3f()
        for (r in 1 until rows) {
            for (c in 0 until 2) {
                s.position(r * 2 + c, p)
                assertEquals(0f, p.x, 0.02f, "row $r hangs below the pins")
                assertEquals(-r * spacing, p.y, 0.02f * r * spacing + 0.002f, "row $r hangs at rest length")
                s.position((r - 1) * 2 + c, q)
                assertEquals(spacing, dist(p, q), 0.02f * spacing, "segment $r keeps its rest length")
            }
        }
    }

    @Test
    fun windAndMovingThroughStillAir_bendTheClothTheSameWay() {
        val rows = 5
        val columns = 3
        val rest = verticalStrip(rows, columns)
        val windy = solver(rows, columns, rest, profile())
        windy.wind = WindField(directionDeg = 90f, speed = 8f, gustStrength = 0f, turbulence = 0f)
        windy.run(4f)
        val moving = solver(rows, columns, rest, profile())
        moving.run(4f) { t -> moving.moveTargets(rest, -8f * t, 0f, 0f) }

        val bottom = (rows - 1) * columns + 1
        val target = Vector3f()
        val a = windy.position(bottom, Vector3f())
        val b = moving.position(bottom, Vector3f()).sub(restOf(rest, bottom, target, -32f))
        a.sub(restOf(rest, bottom, target))
        assertTrue(a.x > 0.05f, "8 m/s of wind blows the hem downwind: ${a.x}")
        assertTrue(a.distance(b) < 0.01f, "head wind $a and running at 8 m/s $b bend it the same way")
    }

    @Test
    fun maxDistance_holdsInAStorm() {
        val rows = 4
        val columns = 3
        val profile = profile().copy(maxDistanceTop = 0.02f, maxDistanceBottom = 0.1f)
        val topology = clothGrid(rows, columns, verticalStrip(rows, columns), profile)
        val s = ClothSolver(topology, profile)
        s.wind = WindField(directionDeg = 90f, speed = WindField.STORM)
        val p = Vector3f()
        val target = Vector3f()
        var worst = 0f
        repeat(180) {
            s.advance(1f / 60f)
            for (i in columns until s.particleCount) {
                s.position(i, p)
                val excess = p.distance(restOf(topology.rest, i, target)) - topology.maxDistance[i]
                worst = max(worst, excess)
            }
        }
        assertTrue(worst < 1e-4f, "max distance exceeded by $worst m")
        s.position(s.particleCount - 1, p)
        assertTrue(p.x > 0.05f, "the storm still moves the hem within its max distance: ${p.x}")
    }

    @Test
    fun bodyCapsule_pushesTheClothOut() {
        val rows = 5
        val columns = 3
        val s = solver(rows, columns, verticalStrip(rows, columns), profile())
        val radius = 0.08f
        val a = Vector3f(0.02f, -0.25f, -0.5f)
        val b = Vector3f(0.02f, -0.25f, 0.5f)
        s.capsules.resize(1)
        s.capsules.set(0, a, b, radius)
        s.run(3f)
        val p = Vector3f()
        for (i in columns until s.particleCount) {
            s.position(i, p)
            val axisDistance = sqrt((p.x - a.x) * (p.x - a.x) + (p.y - a.y) * (p.y - a.y))
            val outside = axisDistance >= radius + s.profile.collisionMargin - 1e-3f
            assertTrue(outside, "particle $i inside the capsule: $axisDistance")
        }
        s.position(s.particleCount - 1, p)
        assertTrue(abs(p.x) > 0.05f, "the hem is pushed around the capsule: ${p.x}")
    }

    @Test
    fun thirtyAndHundredFortyFourFps_giveTheSameCloth() {
        val rows = 4
        val columns = 8
        val rest = FloatArray(rows * columns * 3)
        for (r in 0 until rows) for (c in 0 until columns) {
            val angle = c * 2.0 * Math.PI / columns
            val o = (r * columns + c) * 3
            rest[o] = 0.2f * cos(angle).toFloat()
            rest[o + 1] = -r * spacing
            rest[o + 2] = 0.2f * sin(angle).toFloat()
        }
        fun simulate(dt: Float): ClothSolver {
            val profile = ClothProfile(inertiaScale = 0.6f, maxDistanceBottom = 0.3f)
            val s = ClothSolver(clothGrid(rows, columns, rest, profile), profile)
            s.wind = WindField(directionDeg = 30f, speed = 6f, gustStrength = 0.4f, gustScale = 5f, turbulence = 0.3f)
            s.capsules.resize(1)
            val a = Vector3f()
            val b = Vector3f()
            s.run(1.5f, dt) { t ->
                val dx = 1.5f * t
                val dz = 0.5f * t
                s.moveTargets(rest, dx, 0f, dz)
                s.capsules.set(0, a.set(dx, -0.1f, dz), b.set(dx, -0.4f, dz), 0.17f)
            }
            return s
        }
        val slow = simulate(1f / 30f)
        val fast = simulate(1f / 144f)
        val p = Vector3f()
        val q = Vector3f()
        var worst = 0f
        for (i in 0 until slow.particleCount) {
            worst = max(worst, slow.renderPosition(i, p).distance(fast.renderPosition(i, q)))
        }
        assertTrue(worst < 1e-4f, "30 and 144 fps differ by $worst m")
        var moved = 0f
        for (i in 0 until slow.particleCount) {
            slow.position(i, p)
            moved = max(moved, p.distance(rest[i * 3] + 2.25f, rest[i * 3 + 1], rest[i * 3 + 2] + 0.75f))
        }
        assertTrue(moved > 0.02f, "the cloth moved off its pose: $moved m")
    }

    @Test
    fun fastWearer_neverDrawsFreeParticlesBehindTheirMaxDistance() {
        val rest = verticalStrip(4, 3)
        val profile = profile().copy(maxDistanceTop = 0f, maxDistanceBottom = 0.05f)
        for (dt in listOf(1f / 60f, 1f / 45f, 1f / 144f)) {
            val s = solver(4, 3, rest, profile)
            val at = Vector3f()
            val target = Vector3f()
            s.run(1f, dt) { t ->
                s.moveTargets(rest, 12f * t, 0f, 0f)
            }
            for (i in 0 until s.particleCount) {
                val lag = s.renderPosition(i, at).distance(s.target(i, target))
                assertTrue(lag <= 0.0501f, "particle $i is $lag m from its place at $dt s a frame")
            }
        }
    }

    @Test
    fun maxInset_keepsAGarmentOffTheBodyInAnyWind() {
        val columns = 8
        val rows = 3
        val rest = FloatArray(rows * columns * 3)
        val normals = Array(columns) { c ->
            val angle = c * 2 * PI.toFloat() / columns
            Vector3f(cos(angle), 0f, sin(angle))
        }
        for (i in 0 until rows * columns) {
            val n = normals[i % columns]
            rest[i * 3] = n.x * 0.2f
            rest[i * 3 + 1] = i / columns * -0.1f
            rest[i * 3 + 2] = n.z * 0.2f
        }
        fun deepest(inset: Float): Float {
            val s = solver(rows, columns, rest, ClothProfile(maxInset = inset))
            s.wind = WindField(directionDeg = 30f, speed = 16f)
            s.run(2f)
            val at = Vector3f()
            val target = Vector3f()
            return (0 until s.particleCount).maxOf { i ->
                -s.position(i, at).sub(s.target(i, target)).dot(normals[i % columns])
            }
        }
        assertTrue(deepest(1f) > 0.02f, "without a limit the wind pushes it in: ${deepest(1f)} m")
        assertTrue(deepest(0f) < 0.002f, "${deepest(0f)} m inside")
    }

    @Test
    fun teleport_snapsToTheAnimatedPoseWithZeroVelocity() {
        val rows = 4
        val columns = 3
        val rest = verticalStrip(rows, columns)
        val s = solver(rows, columns, rest, profile())
        s.wind = WindField(directionDeg = 90f, speed = 8f)
        s.run(1f)
        val resets = s.resetCount
        s.moveTargets(rest, 0.5f, 0f, 0f)
        s.advance(1f / 60f)
        assertEquals(resets, s.resetCount, "half a metre is motion, not a teleport")

        s.moveTargets(rest, 50f, 0f, 3f)
        s.advance(1f / 60f)
        assertEquals(resets + 1, s.resetCount)
        val p = Vector3f()
        val vel = Vector3f()
        for (i in 0 until s.particleCount) {
            val target = Vector3f(rest[i * 3] + 50f, rest[i * 3 + 1], rest[i * 3 + 2] + 3f)
            assertTrue(s.renderPosition(i, p).distance(target) < 0.01f, "particle $i snapped to $target: $p")
            assertTrue(s.velocity(i, vel).length() < 1f, "particle $i restarts from rest: $vel")
        }
    }
}
