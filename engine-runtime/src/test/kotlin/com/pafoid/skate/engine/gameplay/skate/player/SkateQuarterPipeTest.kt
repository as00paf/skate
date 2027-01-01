package com.pafoid.skate.engine.gameplay.skate.player

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.gameplay.skate.prefabs.ObstacleShape
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateparkShapes
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

/** Up a quarter pipe and back, on both physics backends. */
class SkateQuarterPipeTest {

    private val rigs = ArrayList<RidingRig>()

    @AfterEach
    fun tearDown() = rigs.forEach { it.world.destroy() }

    private class Frame(val feet: Vector3f, val speed: Float, val state: SkateState, val fakie: Boolean)

    private data class Path(val yaw: Float = 180f, val from: Float = 0.3f, val pipe: ObstacleShape = PIPE)

    /** From just before the foot until he is back there. */
    private fun ride(
        backend: PhysicsBackend, speed: Float, path: Path = Path(),
        each: (RidingRig) -> Unit = {},
    ): List<Frame> {
        val (yaw, from, pipe) = path
        val foot = pipe.hulls.flatten().maxOf { it.z }
        val solids = listOf(
            RidingRig.solid("Flat", Vector3f(0f, -0.5f, 0f)).addComponent(BoxCollider3D(Vector3f(50f, 0.5f, 50f))),
            RidingRig.solid("Pipe", Vector3f(0f, 0f, -foot)).addComponent(CompoundHullCollider3D(pipe.hulls)),
        )
        val rig = RidingRig(backend, solids, Vector3f(0f, 0.15f, 3f)).also { rigs += it }
        repeat(20) { rig.frame() }
        val heading = Vector3f(0f, 0f, 1f).rotateY(Math.toRadians(yaw.toDouble()).toFloat())
        rig.place(Vector3f(0f, if (from < DECK) 1.6f else 0.1f, from), yaw, heading.mul(speed))
        val frames = ArrayList<Frame>()
        repeat(400) {
            each(rig)
            rig.frame()
            frames += Frame(rig.feet, rig.speed, rig.skate.state, rig.skate.fakie)
            if (frames.size > 10 && rig.feet.z > maxOf(from, 0.3f)) return frames
        }
        return frames
    }

    private fun trace(frames: List<Frame>) = frames.joinToString("\n", "\n") {
        "%.3f %.3f %.3f  %.2f m/s %s".format(it.feet.x, it.feet.y, it.feet.z, it.speed, it.state)
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun QuarterPipe_UpAndBack_GivesBackTheSpeed(backend: PhysicsBackend) {
        for (speed in listOf(3f, 5f, 7f)) for (i in 0 until 6) {
            val from = 0.25f + 0.0137f * i
            val frames = ride(backend, speed, Path(from = from))
            val back = frames.last()
            assertTrue(back.feet.z > from, "$speed m/s: does not come back ${trace(frames)}")
            assertTrue(back.speed in 0.9f * speed..speed, "$speed m/s: back at ${back.speed} ${trace(frames)}")
            assertTrue(back.fakie, "rolls back tail first")
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun QuarterPipe_AboveTheLip_HeFliesStraightUp_AndLandsOnTheFace(backend: PhysicsBackend) {
        val frames = ride(backend, 7f)
        val above = frames.filter { it.feet.y > 1.5f }
        assertTrue(above.maxOf { it.feet.y } > 2.1f, "height ${above.maxOfOrNull { it.feet.y }}")
        assertEquals(above.first().feet.z, above.last().feet.z, 0.05f, "straight up and down")
        assertTrue(above.any { it.state == SkateState.AIR })
        assertTrue(frames.none { it.state == SkateState.BAIL }, trace(frames))
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun QuarterPipe_ThatEndsVertical_IsRiddenToItsTop(backend: PhysicsBackend) {
        for (speed in listOf(5f, 7f)) {
            val frames = ride(backend, speed, Path(pipe = SkateparkShapes.quarterPipe(1.8f)))
            assertTrue(frames.last().speed in 0.9f * speed..speed, "$speed m/s: ${trace(frames)}")
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun QuarterPipe_RiddenAtAnAngle_TurnsHimDown(backend: PhysicsBackend) {
        for (yaw in listOf(200f, 230f)) {
            val frames = ride(backend, 5f, Path(yaw = yaw))
            assertTrue(frames.last().speed in 4.4f..5f, "$yaw degrees: ${trace(frames)}")
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun QuarterPipe_RolledOffItsDeck_IsCaughtOnTheFace(backend: PhysicsBackend) {
        val frames = ride(backend, 1f, Path(yaw = 0f, from = -2f))
        assertTrue(frames.none { it.state == SkateState.BAIL }, trace(frames))
        assertTrue(frames.last().speed > 3.5f, trace(frames))
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun QuarterPipe_BrakingOnTheWall_HeDoesNotHangThere(backend: PhysicsBackend) {
        val frames = ride(backend, 5f) { it.move.set(0f, if (it.feet.y > 0.9f) -1f else 0f) }
        assertTrue(frames.last().feet.y < 0.5f, trace(frames))
    }

    private companion object {
        /** Farther back he starts on the deck. */
        const val DECK = -1.8f
        val PIPE = SkateparkShapes.quarterPipe(width = 12f)
    }
}
