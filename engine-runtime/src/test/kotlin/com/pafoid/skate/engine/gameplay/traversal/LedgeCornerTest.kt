package com.pafoid.skate.engine.gameplay.traversal

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** He faces +Z at a 2 m wall at z = 3, which ends or meets another one 0.8 m to his side. */
class LedgeCornerTest {
    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    enum class Kind { OUTER, INNER }

    /** [side] is 1 for a corner on his right, which is -X. */
    private inner class Course(
        backend: PhysicsBackend, val kind: Kind, degrees: Int, val side: Float, top: Float = TOP, length: Float = 2f,
    ) {
        private val physics = PhysicsBackends.create(backend).also { worlds += it }
        private val step = TraversalStep(ScenePhysicsQueries.of(physics))
        val c = TraversalComponent()
        val body = SlidingBody(Vector3f(0f, 0f, 2.6f), Vector3f())
        val corner = Vector3f(-0.8f * side, TOP, 3f)
        private val angle = Math.toRadians(degrees.toDouble()).toFloat()
        private val into = if (kind == Kind.OUTER) sin(angle) else -sin(angle)
        val along = Vector3f(-side * cos(angle), 0f, into)
        val normal = Vector3f(-side * abs(into), 0f, -cos(angle)).also { if (kind == Kind.INNER) it.x = -it.x }

        init {
            val end = Vector3f(corner).fma(length, along)
            if (kind == Kind.OUTER) {
                prism(TOP, Vector3f(side, 0f, 3f), corner, end, Vector3f(side, 0f, end.z))
            } else {
                prism(TOP, Vector3f(side, 0f, 3f), Vector3f(-2f * side, 0f, 3f), Vector3f(-2f * side, 0f, 4f),
                    Vector3f(side, 0f, 4f))
                prism(top, corner, end, Vector3f(end).fma(-0.6f, normal), Vector3f(corner).fma(-0.6f, normal))
            }
        }

        fun prism(top: Float, vararg base: Vector3f) {
            val points = base.flatMap { listOf(Vector3f(it.x, 0f, it.z), Vector3f(it.x, top, it.z)) }
            val middle = points.fold(Vector3f()) { sum, p -> sum.add(p) }.div(points.size.toFloat())
            val hull = CustomCollider3D(points.map { it.sub(middle, Vector3f()) })
            val prism = GameObject("Prism").addComponent(Transform(middle))
            physics.add(prism.addComponent(RigidBody3D(0f)).addComponent(hull))
        }

        fun frame(stick: Vector3f = Vector3f(), jump: Boolean = false) {
            val facing = MotionMath.directionOfYaw(body.yaw)
            step.update(c, body, TraversalInput(facing, 0f, !body.kinematic, jump, stick), DT)
        }

        fun hang() {
            physics.step(DT)
            frame(jump = true)
            repeat(30) { frame() }
            assertEquals(TraversalState.HANG, c.state, "${c.lastReading.move} ${c.lastLedgeRefusal}")
        }

        private fun offEdges(hand: Vector3f): Float {
            val from = Vector3f(hand).sub(corner)
            val before = Vector3f(side, 0f, 0f)
            return listOf(before, along).minOf { way ->
                Vector3f(way).mul(from.dot(way).coerceAtLeast(0f)).distance(from)
            }
        }

        private fun clearOfWalls(feet: Vector3f): Float {
            val from = Vector3f(feet).sub(corner)
            val faces = listOf(-from.z, from.dot(normal))
            return if (kind == Kind.OUTER) offEdges(Vector3f(feet).setComponent(1, TOP)) else faces.min()
        }

        /** Round the corner with the stick still held, until he is on the other wall. */
        fun goRound(stick: Vector3f) {
            var turns = false
            for (frame in 0 until 200) {
                val from = body.feet
                frame(stick)
                val hold = c.hold.orFail()
                val at = "frame $frame at ${body.feet}"
                assertEquals(TraversalState.SHIMMY, c.state, at)
                assertTrue(body.feet.distance(from) < 1.8f * c.ledgeTuning.shimmySpeed * DT, "$at, from $from")
                assertTrue(clearOfWalls(body.feet) > 0.2f, "$at: in the wall")
                for (hand in listOf(hold.leftHand(c.ledgeTuning), hold.rightHand(c.ledgeTuning))) {
                    assertTrue(offEdges(hand) < 0.085f, "$at: a hand at $hand")
                }
                turns = turns || hold.corner != null
                if (turns && hold.corner == null) return
            }
            throw AssertionError("not round: ${body.feet}, turns $turns")
        }
    }

    @ParameterizedTest
    @MethodSource("corners")
    fun Shimmy_GoesRoundACornerAndBack_WithTheStickHeldStill(
        backend: PhysicsBackend, kind: Kind, degrees: Int, side: Float,
    ) = with(Course(backend, kind, degrees, side)) {
        hang()
        val stick = Vector3f(-side, 0f, 0f)
        goRound(stick)
        val tuning = c.ledgeTuning
        val off = Vector3f(body.feet).sub(corner)
        assertEquals(tuning.wallGap, off.dot(normal), HULL, "off the new wall")
        assertEquals(MotionMath.yawOfDirection(Vector3f(normal).negate()), body.yaw, 0.02f, "facing it")
        val hand = Vector3f(c.hold.orFail().rightHand(tuning)).sub(corner)
        assertEquals(tuning.palmOut, hand.dot(normal), HULL, "the palm on the new edge")
        assertEquals(tuning.palmUp, hand.y, HULL)
        val before = body.feet
        repeat(5) { frame(stick) }
        assertTrue(Vector3f(body.feet).sub(before).dot(along) > 0.05f, "and on along it")
        goRound(stick.negate())
        assertEquals(3f - tuning.wallGap, body.feet.z, HULL, "back on the first wall")
    }

    @ParameterizedTest
    @MethodSource("refused")
    fun Shimmy_StopsAtACornerItCannotGoRound(backend: PhysicsBackend, what: String, side: Float) {
        val course = when (what) {
            "too wide outside" -> Course(backend, Kind.OUTER, 50, side)
            "too wide inside" -> Course(backend, Kind.INNER, 50, side)
            "too sharp inside" -> Course(backend, Kind.INNER, 130, side)
            "higher wall" -> Course(backend, Kind.INNER, 90, side, top = TOP + 1f)
            "short edge" -> Course(backend, Kind.OUTER, 90, side, length = 0.4f)
            else -> Course(backend, Kind.OUTER, 90, side).apply {
                val x = -side * 1.2f
                prism(
                    TOP, Vector3f(x, 0f, 2.9f), Vector3f(x, 0f, 4f), Vector3f(2f * x, 0f, 4f),
                    Vector3f(2f * x, 0f, 2.9f),
                )
            }
        }
        with(course) {
            hang()
            repeat(200) { frame(Vector3f(-side, 0f, 0f)) }
            assertNull(c.hold.orFail().corner)
            assertEquals(3f - c.ledgeTuning.wallGap, body.feet.z, 0.01f, "$what: on the first wall")
            val room = 0.8f - abs(body.feet.x)
            assertTrue(room in 0.15f..0.35f, "$what: $room from the corner")
        }
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun TheWayRound_IsForgottenWhenTheStickIsLetGoOrTurned(backend: PhysicsBackend) {
        val turned = Vector3f(-1f, 0f, 0f).rotateY(Math.toRadians(65.0).toFloat())
        for (next in listOf(Vector3f(), turned)) {
            with(Course(backend, Kind.OUTER, 90, 1f)) {
                hang()
                goRound(Vector3f(-1f, 0f, 0f))
                if (next.length() > 0f) frame(next) else frame()
                assertNull(c.keptWay, "$next")
                frame(Vector3f(-1f, 0f, 0f))
                assertEquals(TraversalState.DROP, c.state, "now away from the wall he is on")
            }
        }
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun OnTheCorner_HeStopsAndGoesEitherWay(backend: PhysicsBackend) {
        for ((stick, end) in listOf(Vector3f(1f, 0f, 0f) to 2.7f, Vector3f(0f, 0f, 1f) to null)) {
            with(Course(backend, Kind.OUTER, 90, 1f)) {
                hang()
                repeat(120) { if (c.hold?.corner?.let { it.at > 0f } != true) frame(Vector3f(-1f, 0f, 0f)) }
                val at = body.feet
                repeat(20) { frame() }
                assertEquals(TraversalState.HANG, c.state)
                assertEquals(at, body.feet)
                goRound(stick)
                if (end != null) {
                    assertEquals(end, body.feet.z, 0.01f)
                } else {
                    assertEquals(corner.x - c.ledgeTuning.wallGap, body.feet.x, 0.01f)
                }
            }
        }
    }

    companion object {
        private const val DT = 1f / 60f
        private const val TOP = 2f

        private const val HULL = 0.02f

        @JvmStatic
        fun backends(): List<PhysicsBackend> = PhysicsBackends.core()

        @JvmStatic
        fun corners(): List<Arguments> = backends().flatMap { b ->
            Kind.entries.flatMap { k ->
                listOf(60, 90, 120).flatMap { d -> listOf(1f, -1f).map { arguments(b, k, d, it) } }
            }
        }

        @JvmStatic
        fun refused(): List<Arguments> = backends().flatMap { b ->
            listOf("too wide outside", "too wide inside", "too sharp inside", "higher wall", "short edge", "no room")
                .flatMap { w -> listOf(1f, -1f).map { arguments(b, w, it) } }
        }
    }
}
