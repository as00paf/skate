package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.JointType
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.TriggerEntered
import com.pafoid.skate.engine.events.TriggerExited
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class PhysicsSystemInactiveBodiesTest {
    companion object {
        private const val DT = 1f / 60f

        @JvmStatic
        fun backends(): List<PhysicsBackend> = PhysicsBackends.core() + PhysicsBackend.SIMPLE

        @JvmStatic
        fun native(): List<PhysicsBackend> = PhysicsBackends.core()
    }

    private val worlds = ArrayList<IPhysics3D>()
    private val entered = ArrayList<TriggerEntered>()
    private val exited = ArrayList<TriggerExited>()

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private class Play(val physics: PhysicsSystem, val manager: SystemManager, val scene: Scene) {
        fun run(frames: Int) = repeat(frames) { manager.update(DT) }
        fun hits(x: Float) =
            physics.queries.raycastAll(Vector3f(x, 50f, 0f), Vector3f(x, -50f, 0f)).map { it.gameObject?.name }

        fun overlaps(at: Vector3f) =
            physics.queries.overlap(ColliderShape.Box(Vector3f(0.4f), 0.01f), at).map { it.name }
    }

    private fun play(backend: PhysicsBackend, vararg objects: GameObject, running: Boolean = true): Play {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        val events = EventSystem()
        events.subscribe<TriggerEntered> { entered += it }
        events.subscribe<TriggerExited> { exited += it }
        val physics = PhysicsSystem(mockk(relaxed = true), events, world)
        val manager = SystemManager().apply { addSystem(physics); addSystem(PhysicsFrameSystem(physics)); start() }
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            objects.forEach { addChild(it) }
        }
        manager.loadScene(scene)
        scene.isRunning = running
        return Play(physics, manager, scene)
    }

    private fun box(name: String, at: Vector3f, half: Vector3f = Vector3f(0.25f), type: BodyType = BodyType.Dynamic) =
        GameObject(name)
            .addComponent(Transform(Vector3f(at)))
            .addComponent(RigidBody3D(if (type == BodyType.Static) 0f else 1f, type))
            .addComponent(BoxCollider3D(Vector3f(half)))

    private fun slab(at: Vector3f = Vector3f()) = box("Slab", at, Vector3f(5f, 0.5f, 5f), BodyType.Static)

    private fun GameObject.body() = checkNotNull(getComponent<RigidBody3D>())

    private fun GameObject.position() = checkNotNull(getComponent<Transform>()).translation

    private fun near(expected: Vector3f, actual: Vector3f, tolerance: Float, message: String) =
        assertTrue(expected.distance(actual) <= tolerance, "$message: expected $expected, was $actual")

    @ParameterizedTest
    @MethodSource("backends")
    fun InactiveBody_NeitherMovesNorAnswersQueries_AndFallsFromItsTransformAtRestOnceActive(backend: PhysicsBackend) {
        val ball = box("Ball", Vector3f(0f, 10f, 0f))
        val p = play(backend, ball)
        p.run(30)
        ball.isEnabled = false
        p.run(1)
        val parked = Vector3f(ball.position())
        assertTrue(parked.y < 9.5f, "$backend: it was falling")

        p.run(60)

        near(parked, ball.position(), 0f, "$backend: parked")
        assertNull(ball.body().rawBody, "$backend: out of the world")
        assertEquals(emptyList<String?>(), p.hits(0f), "$backend: raycast")
        assertEquals(emptyList<String>(), p.overlaps(parked), "$backend: overlap")

        ball.isEnabled = true
        p.run(1)
        near(parked, ball.position(), 0.02f, "$backend: restored at its transform")
        near(Vector3f(), ball.body().linearVelocity, 0.2f, "$backend: at rest")
        assertEquals(listOf("Ball"), p.hits(0f), "$backend: raycast")
        p.run(30)
        assertTrue(ball.position().y < parked.y - 0.5f, "$backend: falls again")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun InactiveGround_LetsBodiesThrough_AndHoldsThemAgainOnceActive(backend: PhysicsBackend) {
        val ground = slab().also { it.isEnabled = false }
        val first = box("First", Vector3f(0f, 2f, 0f))
        val second = box("Second", Vector3f(2f, 200f, 0f))
        val p = play(backend, ground, first, second)

        p.run(90)
        assertTrue(first.position().y < -2f, "$backend: fell through")

        ground.isEnabled = true
        second.position().set(2f, 2f, 0f)
        p.physics.teleport(second)
        p.run(120)
        assertTrue(second.position().y > 0.5f, "$backend: held at ${second.position()}")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun BodyRestingOnGroundThatGoesInactive_Falls(backend: PhysicsBackend) {
        val ground = slab()
        val crate = box("Crate", Vector3f(0f, 1f, 0f))
        val p = play(backend, ground, crate)
        p.run(600)
        assertTrue(crate.position().y > 0.5f, "$backend: rests")

        ground.isEnabled = false
        p.run(60)

        assertTrue(crate.position().y < -1f, "$backend: still at ${crate.position()}")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun DisabledParent_TakesItsChildrensBodiesOut_AndBringsThemBackWhereTheParentIs(backend: PhysicsBackend) {
        val child = slab(Vector3f(0f, 1f, 0f))
        val group = GameObject("Group").addComponent(Transform())
        val root = GameObject("Root").addComponent(Transform())
        group.addChild(child)
        root.addChild(group)
        val p = play(backend, root)
        p.run(2)
        assertEquals(listOf("Slab"), p.hits(0f), backend.name)

        root.isEnabled = false
        p.run(2)
        assertTrue(child.isEnabled, "$backend: the child keeps its own flag")
        assertEquals(emptyList<String?>(), p.hits(0f), backend.name)
        assertEquals(0, p.physics.worldBodyCount, backend.name)

        root.position().set(20f, 0f, 0f)
        root.isEnabled = true
        p.run(2)
        assertEquals(emptyList<String?>(), p.hits(0f), backend.name)
        assertEquals(listOf("Slab"), p.hits(20f), backend.name)
        assertEquals(1, p.physics.worldBodyCount, backend.name)
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun DisabledParent_ActiveChildStaysOutWhenOnlyTheParentIsEnabledAgain(backend: PhysicsBackend) {
        val child = box("Ball", Vector3f(0f, 5f, 0f)).also { it.isEnabled = false }
        val parent = GameObject("Parent").addComponent(Transform()).also { it.addChild(child); it.isEnabled = false }
        val p = play(backend, parent)
        p.run(2)

        parent.isEnabled = true
        p.run(5)

        assertNull(child.body().rawBody, backend.name)
        near(Vector3f(0f, 5f, 0f), child.position(), 0f, backend.name)
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun BodyMovedInTheFrameItIsParked_StaysThere_AndTakesTheVelocitySetWhileInactive(backend: PhysicsBackend) {
        val ball = box("Ball", Vector3f(0f, 10f, 0f))
        val p = play(backend, ball)
        p.run(10)

        ball.isEnabled = false
        ball.position().set(7f, 3f, 0f)
        p.physics.onFrame(DT, 1f)
        near(Vector3f(7f, 3f, 0f), ball.position(), 0f, "$backend: the frame keeps the new pose")
        p.physics.teleport(ball)
        assertNull(ball.body().rawBody, "$backend: a teleport does not bring it back")
        p.run(5)

        ball.isEnabled = true
        ball.body().linearVelocity = Vector3f(6f, 0f, 0f)
        p.run(31)
        assertTrue(ball.position().x > 9f, "$backend: thrown, at ${ball.position()}")
    }

    private fun GameObject.recycle(change: () -> Unit) {
        isEnabled = false
        change()
        isEnabled = true
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun StaticBodySwitchedOffMovedAndOnInOneFrame_IsWhereItsObjectIs(backend: PhysicsBackend) {
        val slab = slab()
        val child = slab(Vector3f(0f, 0f, 0f)).also { it.name = "Child" }
        val parent = GameObject("Parent").addComponent(Transform(Vector3f(40f, 0f, 0f))).also { it.addChild(child) }
        val p = play(backend, slab, parent)
        p.run(5)

        slab.recycle { slab.position().set(20f, 0f, 0f) }
        parent.recycle { parent.position().set(60f, 0f, 0f) }
        p.run(1)

        near(Vector3f(20f, 0f, 0f), slab.position(), 0f, "$backend: the object")
        val hits = listOf(0f, 20f, 40f, 60f).map { p.hits(it) }
        assertEquals(listOf(emptyList(), listOf("Slab"), emptyList(), listOf("Child")), hits, backend.name)
        assertEquals(2, p.physics.worldBodyCount, backend.name)
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun GroundSwitchedOffMovedAndOnInOneFrame_HoldsWhatStandsWhereItCame(backend: PhysicsBackend) {
        val ground = slab()
        val crate = box("Crate", Vector3f(20f, 0.8f, 0f))
        val p = play(backend, ground, crate)
        p.run(1)

        ground.recycle { ground.position().set(20f, 0f, 0f) }
        p.run(60)

        assertTrue(crate.position().y > 0.5f, "$backend: held at ${crate.position()}")
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun FallingBodySwitchedOffAndOnInOneFrame_RestartsAtRest_OrWithTheVelocitySetMeanwhile(backend: PhysicsBackend) {
        val dropped = box("Dropped", Vector3f(0f, 50f, 0f))
        val thrown = box("Thrown", Vector3f(10f, 50f, 0f))
        val p = play(backend, dropped, thrown)
        p.run(60)

        dropped.recycle { dropped.position().set(0f, 20f, 0f) }
        thrown.recycle { thrown.position().set(10f, 20f, 0f) }
        thrown.body().linearVelocity = Vector3f(6f, 0f, 0f)
        p.run(1)

        near(Vector3f(0f, 20f, 0f), dropped.position(), 0.02f, "$backend: restarted")
        near(Vector3f(), dropped.body().linearVelocity, 0.4f, "$backend: at rest")
        near(Vector3f(6f, 0f, 0f), thrown.body().linearVelocity, 0.4f, "$backend: thrown")
    }

    @ParameterizedTest
    @MethodSource("native")
    fun CharacterSwitchedOffMovedAndOnInOneFrame_StandsAtItsTransform(backend: PhysicsBackend) {
        val walker = GameObject("Walker").addComponent(Transform(Vector3f(0f, 8f, 0f))).addComponent(CharacterBody3D())
        val p = play(backend, walker)
        p.run(20)

        walker.recycle { walker.position().set(3f, 4f, 0f) }
        p.run(1)

        near(Vector3f(3f, 4f, 0f), walker.position(), 0.02f, backend.name)
        assertEquals(listOf("Walker"), p.hits(3f).distinct(), backend.name)
    }

    @ParameterizedTest
    @MethodSource("backends")
    fun InactiveInEditMode_LeavesTheWorldUntilActive(backend: PhysicsBackend) {
        val ground = slab()
        val p = play(backend, ground, running = false)
        p.run(1)
        assertEquals(listOf("Slab"), p.hits(0f), backend.name)

        ground.isEnabled = false
        p.run(1)
        assertEquals(emptyList<String?>(), p.hits(0f), backend.name)

        ground.isEnabled = true
        p.run(1)
        assertEquals(listOf("Slab"), p.hits(0f), backend.name)
    }

    @ParameterizedTest
    @MethodSource("native")
    fun Trigger_IgnoresInactiveBodies_AndReportsNothingWhileItselfInactive(backend: PhysicsBackend) {
        val zone = slab().also { it.body().isTrigger = true }
        val visitor = box("Visitor", Vector3f(), type = BodyType.Kinematic)
        val p = play(backend, zone, visitor)
        p.run(3)
        assertEquals(1, entered.size, "$backend: entered")

        visitor.isEnabled = false
        p.run(3)
        assertEquals(1, exited.size, "$backend: parking the visitor is an exit")

        zone.isEnabled = false
        visitor.isEnabled = true
        p.run(3)
        assertEquals(1, entered.size, "$backend: an inactive trigger is silent")

        zone.isEnabled = true
        p.run(3)
        assertEquals(2, entered.size, "$backend: entered again")
        assertEquals(1, exited.size, backend.name)
    }

    @ParameterizedTest
    @MethodSource("native")
    fun InactiveCharacter_StopsAndLeavesQueries_AndStandsAtItsTransformOnceActive(backend: PhysicsBackend) {
        val walker = GameObject("Walker").addComponent(Transform(Vector3f(0f, 8f, 0f))).addComponent(CharacterBody3D())
        val parent = GameObject("Parent").addComponent(Transform()).also { it.addChild(walker) }
        val body = checkNotNull(walker.getComponent<CharacterBody3D>())
        val p = play(backend, parent)
        p.run(20)
        assertEquals(listOf("Walker"), p.hits(0f).distinct(), backend.name)

        parent.isEnabled = false
        walker.position().set(3f, 4f, 0f)
        p.run(30)
        assertNull(body.rawCharacter, backend.name)
        near(Vector3f(3f, 4f, 0f), walker.position(), 0f, "$backend: parked")
        assertEquals(emptyList<String?>(), p.hits(0f) + p.hits(3f), backend.name)

        parent.isEnabled = true
        p.run(1)
        assertNotNull(body.rawCharacter, backend.name)
        near(Vector3f(3f, 4f, 0f), walker.position(), 0.02f, "$backend: restored")
        assertEquals(listOf("Walker"), p.hits(3f).distinct(), backend.name)
        p.run(30)
        assertTrue(walker.position().y < 3.5f, "$backend: falls again")
    }

    @ParameterizedTest
    @MethodSource("native")
    fun JointToAnInactiveBody_LetsGo_AndHoldsAgainOnceActive(backend: PhysicsBackend) {
        val hook = box("Hook", Vector3f(0f, 5f, 0f), type = BodyType.Static)
        val lamp = box("Lamp", Vector3f(0f, 4f, 0f)).addComponent(
            JointComponent(JointType.FIXED, connectedBodyGuid = hook.guid, connectedAnchor = Vector3f(0f, -1f, 0f)),
        )
        val p = play(backend, hook, lamp)
        p.run(60)
        near(Vector3f(0f, 4f, 0f), lamp.position(), 0.1f, "$backend: hangs")

        hook.isEnabled = false
        p.run(30)
        assertTrue(lamp.position().y < 3.5f, "$backend: let go, at ${lamp.position()}")

        lamp.isEnabled = false
        p.run(2)
        lamp.position().set(0f, 4f, 0f)
        hook.isEnabled = true
        lamp.isEnabled = true
        p.run(60)
        near(Vector3f(0f, 4f, 0f), lamp.position(), 0.1f, "$backend: hangs again")
    }

    @ParameterizedTest
    @MethodSource("native")
    fun JointToABodyRebuiltAtAnotherScale_Holds(backend: PhysicsBackend) {
        val hook = box("Hook", Vector3f(0f, 5f, 0f), type = BodyType.Static)
        val lamp = box("Lamp", Vector3f(0f, 4f, 0f)).addComponent(
            JointComponent(JointType.FIXED, connectedBodyGuid = hook.guid, connectedAnchor = Vector3f(0f, -1f, 0f)),
        )
        val p = play(backend, hook, lamp)
        p.run(10)

        checkNotNull(hook.getComponent<Transform>()).scale.set(1.5f)
        p.physics.teleport(hook)
        p.run(60)

        near(Vector3f(0f, 4f, 0f), lamp.position(), 0.1f, "$backend: hangs")
    }

    @ParameterizedTest
    @MethodSource("native")
    fun WorldAnchoredJoint_KeepsItsAnchorWhenItsBodyWasInactive(backend: PhysicsBackend) {
        val anchor = Vector3f(0f, 5f, 0f)
        val bob = box("Bob", Vector3f(2f, 5f, 0f)).addComponent(
            JointComponent(
                JointType.HINGE, anchor = Vector3f(-2f, 0f, 0f),
                axis = Vector3f(0f, 0f, 1f), connectedAxis = Vector3f(0f, 0f, 1f), limitMin = -3f, limitMax = 3f,
            ),
        )
        val p = play(backend, bob)
        p.run(30)
        assertTrue(bob.position().y < 4.5f, "$backend: swings")

        bob.isEnabled = false
        p.run(10)
        assertEquals(0, p.physics.worldBodyCount, "$backend: neither the body nor its anchor stays")
        bob.isEnabled = true

        repeat(120) {
            p.run(1)
            val distance = bob.position().distance(anchor)
            assertEquals(2f, distance, 0.15f, "$backend: around the anchor, at ${bob.position()}")
        }
    }

    @ParameterizedTest
    @MethodSource("native")
    fun InactiveRagdoll_LeavesTheWorld_AndResumesItsPoseOnceActive(backend: PhysicsBackend) {
        val root = Bone(0, "Hips").apply { children += Bone(1, "Spine").apply { children += Bone(2, "Head") } }
        val ragdoll = RagdollComponent()
        val doll = GameObject("Doll").addComponent(Transform(Vector3f(0f, 10f, 0f)))
            .addComponent(SkeletonComponent(SkeletonPose(Skeleton(root, 3)))).addComponent(ragdoll)
        val p = play(backend, doll)
        ragdoll.state = RagdollState.RAGDOLL
        p.run(30)
        val bones = p.physics.worldBodyCount
        assertTrue(bones > 0, backend.name)
        fun hips() = ragdoll.boneBodies.getValue("Hips").getLocation(Vector3f())
        val fallen = hips()
        assertTrue(fallen.y < 9.5f, "$backend: fell to $fallen")

        doll.isEnabled = false
        p.run(30)
        assertEquals(0, p.physics.worldBodyCount, backend.name)
        assertFalse(ragdoll.bonesBuilt, backend.name)

        doll.isEnabled = true
        p.run(1)
        assertEquals(bones, p.physics.worldBodyCount, backend.name)
        assertTrue(ragdoll.bonesBuilt, backend.name)
        near(fallen, hips(), 0.2f, "$backend: resumes where it lay")
        p.run(30)
        assertTrue(hips().y < fallen.y - 0.5f, "$backend: falls again")
    }
}
