package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.ClimbKind
import com.pafoid.skate.engine.ecs.components.ClimbableComponent
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.IRigidBodyHandle
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.abs

/** Each move is played on an object that rests and again on one that moves: seen from the object, both are the same. */
class TraversalMovingHoldTest {
    private val worlds = ArrayList<IPhysics3D>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    /** What the player presses, the stick as seen from the object. */
    class Keys(val move: Vector3f = Vector3f(), val jump: Boolean = false, val drop: Boolean = false)

    /** He faces +Z from the origin; the object is a box from [low] to [high]. */
    @Suppress("LongParameterList")
    enum class Move(
        val low: Vector3f, val high: Vector3f, val kind: ClimbKind?, val from: Vector3f,
        val states: Set<TraversalState>,
        val keys: (frame: Int) -> Keys,
        /** A taller part of the object, behind it. */
        val behind: Pair<Vector3f, Vector3f>? = null,
    ) {
        HANG(
            LEDGE_LOW, LEDGE_HIGH, null, Vector3f(0f, 0f, 0.6f), setOf(TraversalState.HANG), { Keys() },
        ),
        SHIMMY(
            LEDGE_LOW, LEDGE_HIGH, null, Vector3f(0f, 0f, 0.6f), setOf(TraversalState.SHIMMY),
            { Keys(if (it > 40) Vector3f(1f, 0f, 0f) else Vector3f()) },
        ),
        CORNER(
            Vector3f(-1f, 0.02f, 1f), Vector3f(1f, 2f, 3f), null, Vector3f(0f, 0f, 0.6f), setOf(TraversalState.SHIMMY),
            { Keys(if (it in 41..130) Vector3f(1f, 0f, 0f) else Vector3f()) },
        ),
        CLIMB_UP(
            LEDGE_LOW, LEDGE_HIGH, null, Vector3f(0f, 0f, 0.6f), setOf(TraversalState.CLIMB_UP),
            { Keys(if (it in 40..45) NORTH else Vector3f()) },
        ),
        DROP(
            LEDGE_LOW, LEDGE_HIGH, null, Vector3f(0f, 0f, 0.6f), setOf(TraversalState.DROP),
            { Keys(drop = it == 60) },
        ),
        WALL(
            Vector3f(-2f, 0.02f, 1f), Vector3f(2f, 5f, 2f), ClimbKind.WALL, Vector3f(0f, 0f, 0.5f),
            setOf(TraversalState.WALL_CLIMB), { Keys(if (it in 0..60) NORTH else Vector3f(), drop = it == 80) },
        ),
        WALL_SIDE(
            Vector3f(-2f, 0.02f, 1f), Vector3f(2f, 5f, 2f), ClimbKind.WALL, Vector3f(0f, 0f, 0.5f),
            setOf(TraversalState.WALL_CLIMB),
            { Keys(if (it in 0..60) NORTH else if (it < 120) Vector3f(1f, 0f, 0f) else Vector3f(), drop = it == 130) },
        ),
        LADDER(
            Vector3f(-0.4f, 0.02f, 1f), Vector3f(0.4f, 5f, 1.1f), ClimbKind.LADDER, Vector3f(0f, 0f, 0.5f),
            setOf(TraversalState.LADDER), { Keys(if (it in 0..60) NORTH else Vector3f(), drop = it == 80) },
        ),
        POLE(
            Vector3f(-0.05f, 0.02f, 1f), Vector3f(0.05f, 5f, 1.1f), ClimbKind.POLE, Vector3f(0f, 0f, 0.5f),
            setOf(TraversalState.POLE), { Keys(if (it in 0..60) NORTH else Vector3f(), jump = it == 80) },
        ),
        BARS(
            Vector3f(-0.4f, 2.4f, -1f), Vector3f(0.4f, 2.5f, 5f), ClimbKind.BARS, Vector3f(0f, 0f, 0.5f),
            setOf(TraversalState.BARS), { Keys(if (it in 0..60) NORTH else Vector3f(), drop = it == 80) },
        ),
        SWING(
            Vector3f(-1f, 2.4f, 0.5f), Vector3f(1f, 2.46f, 0.6f), ClimbKind.SWING, Vector3f(0f, 0f, 0.5f),
            setOf(TraversalState.SWING), { Keys(if (it in 0..39) NORTH else Vector3f(), jump = it == 40) },
        ),
        JUMP_BACK(
            LEDGE_LOW, LEDGE_HIGH, null, Vector3f(0f, 0f, 0.6f), setOf(TraversalState.DROP, TraversalState.JUMP_BACK),
            { Keys(if (it in 60..66) Vector3f(0f, 0f, -1f) else Vector3f(), jump = it == 66) },
        ),
        HOP(
            LEDGE_LOW, Vector3f(5f, 2f, 1.3f), null, Vector3f(0f, 0f, 0.6f), setOf(TraversalState.HOP),
            { Keys(jump = it == 40) }, Vector3f(-5f, 0.02f, 1.3f) to Vector3f(5f, 3.6f, 3f),
        ),
        GET_DOWN(
            Vector3f(-5f, 0.02f, -3f), Vector3f(5f, 3f, 0.4f), null, Vector3f(0f, 3f, 0f),
            setOf(TraversalState.GET_DOWN, TraversalState.HANG), { Keys() },
        ),
        VAULT(
            Vector3f(-3f, 0.02f, 3f), Vector3f(3f, 1f, 3.4f), null, Vector3f(),
            setOf(TraversalState.VAULT), { Keys(NORTH) },
        ),
    }

    enum class Drive { VELOCITY, PLACED }

    private class Motion(val drive: Drive, val velocity: Vector3f, val spin: Float, val fps: Int) {
        val dt = 1f / fps
    }

    /**
     * In the space of the object. [exit] is his speed over a turning object as he lets go, and else his way over it in
     * the time after; after a vault he is on the still ground and runs where the stick points.
     */
    private class Run {
        val seen = ArrayList<Vector3f>()
        val facing = ArrayList<Float>()
        val states = HashSet<TraversalState>()
        var exit = Vector3f()
    }

    private inner class Rig(
        backend: PhysicsBackend, val move: Move, rigidBody: Boolean, val motion: Motion, val turns: Boolean,
    ) {
        private val world = PhysicsBackends.create(backend).also { worlds += it }
        private val physics = PhysicsSystem(mockk(relaxed = true), null, world)
        private val cameras =
            mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        private val manager = SystemManager().apply {
            addSystem(physics)
            addSystem(PhysicsFrameSystem(physics))
            addSystem(GroundProbeSystem(physics.groundQueries))
            addSystem(RespawnSystem())
            addSystem(TraversalSystem(cameras, null, physics.queries))
            addSystem(LocomotionSystem(cameras))
            addSystem(CharacterMotionSystem())
            start()
        }
        val traversal = TraversalComponent()
        private val input = InputStateComponent(source = InputSource.AI).apply { worldMove = true }
        private val walker = GameObject("Walker").addComponent(Transform(Vector3f(move.from).add(0f, 0.02f, 0f)))
        private val held = GameObject("Held")
            .addComponent(Transform(Vector3f(move.low).add(move.high).mul(0.5f)))
            .addComponent(RigidBody3D(1e5f, BodyType.Kinematic))
            .addComponent(move.behind
                ?.let { CompoundHullCollider3D(listOf(corners(move.low to move.high), corners(it))) }
                ?: BoxCollider3D(Vector3f(move.high).sub(move.low).mul(0.5f)))
            .also { go -> move.kind?.let { go.addComponent(ClimbableComponent(it)) } }
        val handle: IRigidBodyHandle get() = held.requireComponent<RigidBody3D>().rawBody.orFail()
        val body: IPhysicsBody3D get() = CharacterBodies.of(walker).orFail()
        val feet: Vector3f
            get() = body.getWorldPosition().sub(0f, if (body is RigidBody3D) ground.footOffset else 0f, 0f)
        private val ground = GroundStateComponent()

        private fun corners(box: Pair<Vector3f, Vector3f>): List<Vector3f> {
            val middle = Vector3f(move.low).add(move.high).mul(0.5f)
            val (low, high) = box
            return (0..7).map { i ->
                Vector3f(
                    if (i and 1 == 0) low.x else high.x, if (i and 2 == 0) low.y else high.y,
                    if (i and 4 == 0) low.z else high.z,
                ).sub(middle)
            }
        }

        init {
            if (rigidBody) {
                walker.addComponent(RigidBody3D(70f))
                    .addComponent(CapsuleCollider3D(radius = 0.25f, height = 1.2f, offset = Vector3f(0f, 0.85f, 0f)))
            } else {
                walker.addComponent(CharacterBody3D())
            }
            walker.addComponent(input).addComponent(PlayerController()).addComponent(ground)
                .addComponent(LocomotionComponent(runSpeed = 6f, acceleration = 32f)).addComponent(traversal)
            val floor = GameObject("Floor").addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
                .addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(Vector3f(40f, 0.5f, 40f)))
            val scene = Scene().apply {
                addComponent(ScenePhysicsComponent())
                addChild(floor)
                addChild(held)
                addChild(walker)
            }
            manager.loadScene(scene)
            scene.isRunning = true
            input.sprintPressed = true
            repeat(20) { manager.update(DT) }
        }

        /** The object starts to move with the frame after the one in which he takes hold. */
        fun play(): Run {
            repeat(motion.fps) { if (!traversal.active) approach(it) }
            val run = Run()
            var frame = 0
            while (holds && frame < 3 * motion.fps) {
                run.states += traversal.state
                run.seen += onObject(feet)
                val turned = MotionMath.yawOfRotation(handle.getRotation(Quaternionf()))
                run.facing += MotionMath.yawOfRotation(body.getRotation().rotateLocalY(-turned))
                press(move.keys(frame++ * 60 / motion.fps))
                drive()
                manager.update(motion.dt)
            }
            run.exit = when {
                holds || move == Move.VAULT -> Vector3f()
                turns && move != Move.CLIMB_UP -> exitSpeed()
                else -> way(if (move == Move.CLIMB_UP) 0.5f else 0.2f)
            }
            return run
        }

        private val holds: Boolean
            get() = traversal.active && (traversal.jump == null || traversal.move != null)

        private fun approach(frame: Int) {
            press(move.keys(-1))
            input.jumpPressed = move != Move.VAULT && move != Move.GET_DOWN && frame > 2
            input.crouchPressed = move == Move.GET_DOWN && frame > 2
            manager.update(motion.dt)
        }

        private fun press(keys: Keys) {
            val stick = handle.getRotation(Quaternionf()).transform(keys.move)
            input.moveDirection.set(stick.x, -stick.z)
            input.jumpPressed = keys.jump
            input.jumpHeld = true
            input.crouchPressed = keys.drop
        }

        private fun exitSpeed(): Vector3f {
            val arm = feet.sub(handle.getLocation(Vector3f()))
            val speed = body.linearVelocity.sub(motion.velocity).sub(Vector3f(0f, motion.spin, 0f).cross(arm))
            return handle.getRotation(Quaternionf()).conjugate().transform(speed)
        }

        private fun way(seconds: Float): Vector3f {
            val from = onObject(feet)
            press(Keys())
            repeat((seconds / motion.dt).toInt()) {
                drive()
                manager.update(motion.dt)
            }
            return onObject(feet).sub(from)
        }

        private fun drive() {
            if (motion.drive == Drive.VELOCITY) {
                handle.linearVelocity = Vector3f(motion.velocity)
                handle.angularVelocity = Vector3f(0f, motion.spin, 0f)
            } else {
                handle.setLocation(handle.getLocation(Vector3f()).fma(motion.dt, motion.velocity))
                handle.setRotation(handle.getRotation(Quaternionf()).rotateLocalY(motion.spin * motion.dt))
            }
        }

        private fun onObject(p: Vector3f): Vector3f =
            handle.getRotation(Quaternionf()).conjugate().transform(Vector3f(p).sub(handle.getLocation(Vector3f())))
    }

    private fun compare(backend: PhysicsBackend, move: Move, drive: Drive, fps: Int = 60, rigidBody: Boolean = false) {
        for (spin in listOf(0f, 0.3f)) {
            fun play(velocity: Vector3f, turn: Float) =
                Rig(backend, move, rigidBody, Motion(drive, velocity, turn, fps), turns = spin != 0f).play()
            val still = play(Vector3f(), 0f)
            assertTrue(still.states.containsAll(move.states), "$backend $move at $fps fps: plays ${still.states}")
            for (velocity in listOf(Vector3f(1f, 0f, 0f), Vector3f(0f, 0f, 1f), Vector3f(0f, 0.6f, -0.8f))) {
                same(still, play(velocity, spin), "$backend $move $drive at $fps fps, $velocity turning $spin")
            }
        }
    }

    private fun same(still: Run, moving: Run, at: String) {
        assertEquals(still.states, moving.states, at)
        assertEquals(still.seen.size, moving.seen.size, "$at: frames")
        val off = still.seen.zip(moving.seen) { a, b -> a.distance(b) }
        assertTrue(off.max() < MAX_DRIFT, "$at: ${off.max()} m off in frame ${off.indexOf(off.max())}")
        val turned = still.facing.zip(moving.facing) { a, b -> abs(MotionMath.wrapAngle(a - b)) }.max()
        assertTrue(turned < 0.03f, "$at: turned by $turned")
        assertEquals(0f, still.exit.distance(moving.exit), MAX_SLIP, "$at: ${moving.exit}, not ${still.exit}")
    }

    @ParameterizedTest
    @MethodSource("moves")
    fun AMoveOnAMovingObject_IsTheMoveOnAStillOne_AndKeepsItsSpeed(backend: PhysicsBackend, move: Move, drive: Drive) =
        compare(backend, move, drive)

    @ParameterizedTest
    @MethodSource("others")
    fun ARigidBodyCharacter_AndOtherFrameRates_FollowToo(
        backend: PhysicsBackend, move: Move, fps: Int, rigidBody: Boolean,
    ) = compare(backend, move, Drive.VELOCITY, fps, rigidBody)

    companion object {
        private const val DT = 1f / 60f
        private const val MAX_DRIFT = 0.03f
        private const val MAX_SLIP = 0.15f
        private val NORTH get() = Vector3f(0f, 0f, 1f)
        private val LEDGE_LOW get() = Vector3f(-5f, 0.02f, 1f)
        private val LEDGE_HIGH get() = Vector3f(5f, 2f, 3f)

        @JvmStatic
        fun others(): List<Arguments> = PhysicsBackends.core().flatMap { b ->
            listOf(Move.DROP, Move.WALL, Move.BARS).flatMap { m ->
                listOf(arguments(b, m, 60, true), arguments(b, m, 30, false), arguments(b, m, 144, false))
            }
        }

        @JvmStatic
        fun moves(): List<Arguments> =
            PhysicsBackends.core().flatMap { b ->
                Move.entries.flatMap { m -> Drive.entries.map { arguments(b, m, it) } }
            }
    }
}
