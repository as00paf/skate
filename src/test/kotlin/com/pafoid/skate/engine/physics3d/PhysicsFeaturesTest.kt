package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** Contract tests every backend in [PhysicsBackends] must pass (PHY-17). */
class PhysicsFeaturesTest {
    private companion object {
        const val CORE = "com.pafoid.skate.engine.physics3d.PhysicsBackends#core"
        const val CONTACTS = "com.pafoid.skate.engine.physics3d.PhysicsBackends#contacts"
    }

    private lateinit var physics: IPhysics3D
    private val dt = 1f / 60f

    private class Recorder : PhysicsContactListener {
        val collisions = mutableListOf<Pair<GameObject, GameObject>>()
        val normals = mutableListOf<Vector3f>()
        val points = mutableListOf<Vector3f>()
        val impulses = mutableListOf<Float>()
        val entered = mutableListOf<Pair<GameObject, GameObject>>()
        val exited = mutableListOf<Pair<GameObject, GameObject>>()

        override fun onCollisionStarted(a: GameObject, b: GameObject, point: Vector3f, normal: Vector3f, impulse: Float) {
            collisions.add(a to b)
            normals.add(Vector3f(normal))
            points.add(Vector3f(point))
            impulses.add(impulse)
        }

        override fun onTriggerEnter(trigger: GameObject, other: GameObject) { entered.add(trigger to other) }
        override fun onTriggerExit(trigger: GameObject, other: GameObject) { exited.add(trigger to other) }
    }

    private fun use(backend: PhysicsBackend) {
        physics = PhysicsBackends.create(backend)
    }

    @AfterEach
    fun tearDown() {
        if (::physics.isInitialized) physics.destroy()
        Physics3DFactory.collisionLayers = CollisionLayerTable()
    }

    private fun body(
        name: String,
        pos: Vector3f,
        half: Vector3f,
        mass: Float,
        scale: Float = 1f,
        configure: RigidBody3D.() -> Unit = {},
    ): GameObject {
        val go = GameObject(name)
        go.addComponent(Transform().apply { translation.set(pos); this.scale.set(scale) })
        go.addComponent(RigidBody3D(mass).apply(configure))
        go.addComponent(BoxCollider3D(Vector3f(half)))
        physics.add(go)
        return go
    }

    private fun ground() = body("Ground", Vector3f(0f, -0.5f, 0f), Vector3f(50f, 0.5f, 50f), 0f)

    private fun steps(count: Int) = repeat(count) { physics.step(dt) }

    private fun y(go: GameObject) = go.getComponent(RigidBody3D::class.java).getWorldPosition().y

    private inline fun <reified T : Any> GameObject.getComponent(c: Class<T>): T = components.filterIsInstance<T>().first()

    @ParameterizedTest
    @MethodSource(CORE)
    fun raycast_HitsClosestBody_ReportsPointNormalAndObject(backend: PhysicsBackend) {
        use(backend)
        val ground = ground()

        val hit = physics.raycast(Vector3f(0f, 10f, 0f), Vector3f(0f, -10f, 0f))

        assertNotNull(hit)
        assertEquals(ground, hit!!.gameObject)
        assertEquals(0f, hit.point.y, 1e-3f)
        assertEquals(0.5f, hit.fraction, 1e-3f)
        assertEquals(1f, hit.normal.y, 1e-3f)
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun raycast_LayerMaskExcludesLayer_ReturnsNull(backend: PhysicsBackend) {
        use(backend)
        ground()

        assertNull(physics.raycast(Vector3f(0f, 10f, 0f), Vector3f(0f, -10f, 0f), layerMask = 2))
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun raycast_ExcludedBody_IsSkipped(backend: PhysicsBackend) {
        use(backend)
        val ground = ground()
        val box = body("Box", Vector3f(0f, 1f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f)
        val from = Vector3f(0f, 10f, 0f)
        val to = Vector3f(0f, -10f, 0f)

        assertEquals(box, physics.raycast(from, to)!!.gameObject)
        assertEquals(ground, physics.raycast(from, to, excludeBody = box.getComponent(RigidBody3D::class.java))!!.gameObject)
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun raycastAll_ReturnsHitsNearestFirst(backend: PhysicsBackend) {
        use(backend)
        val ground = ground()
        val box = body("Box", Vector3f(0f, 1f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 0f)

        val hits = physics.raycastAll(Vector3f(0f, 10f, 0f), Vector3f(0f, -10f, 0f))

        assertEquals(listOf(box, ground), hits.map { it.gameObject })
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun shapeCast_SphereLikeBoxHitsWall_ReportsImpactBeforeEnd(backend: PhysicsBackend) {
        use(backend)
        val wall = body("Wall", Vector3f(10f, 0f, 0f), Vector3f(0.5f, 5f, 5f), 0f)

        val hit = physics.shapeCast(
            ColliderShape.Box(Vector3f(0.25f, 0.25f, 0.25f)),
            Vector3f(0f, 0f, 0f), Vector3f(20f, 0f, 0f),
        )

        assertEquals(wall, hit!!.gameObject)
        assertTrue(hit.fraction in 0.4f..0.5f, "fraction was ${hit.fraction}")
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun collisionLayers_MaskWithoutOtherLayer_BodiesPassThrough(backend: PhysicsBackend) {
        use(backend)
        ground().getComponent(RigidBody3D::class.java).collisionLayer = 1
        val ghost = body("Ghost", Vector3f(0f, 2f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f) {
            collisionLayer = 2
            collisionMask = 4
        }

        steps(120)

        assertTrue(y(ghost) < -2f, "ghost should fall through ground, y=${y(ghost)}")
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun collisionLayers_MatchingMask_BodyRestsOnGround(backend: PhysicsBackend) {
        use(backend)
        ground()
        val box = body("Box", Vector3f(0f, 2f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f) { collisionLayer = 2 }

        steps(180)

        assertEquals(0.5f, y(box), 0.1f)
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun collisionLayerMatrix_PairDisabled_BodiesPassThrough(backend: PhysicsBackend) {
        // PHY-30: layer 0 (ground) and layer 1 (box) no longer collide, though both masks accept everything
        Physics3DFactory.collisionLayers = CollisionLayerTable().withPair(0, 1, false)
        use(backend)
        ground()
        val box = body("Box", Vector3f(0f, 2f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f) { collisionLayer = 2 }

        steps(120)

        assertTrue(y(box) < -2f, "box should fall through ground, y=${y(box)}")
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun collisionLayerMatrix_ChangedAfterBodiesWereAdded_AppliesToThem(backend: PhysicsBackend) {
        use(backend)
        ground()
        val box = body("Box", Vector3f(0f, 2f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f) { collisionLayer = 2 }

        // What PhysicsSystem does when Project Settings replaces the table
        val table = CollisionLayerTable().withPair(0, 1, false)
        box.getComponent(RigidBody3D::class.java).applyCollisionMask(table)
        steps(120)

        assertTrue(y(box) < -2f, "box should fall through ground, y=${y(box)}")
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun physicsMaterial_Restitution_MakesBodyBounce(backend: PhysicsBackend) {
        use(backend)
        body("Ground", Vector3f(0f, -0.5f, 0f), Vector3f(50f, 0.5f, 50f), 0f) { restitution = 1f }
        val bouncy = body("Bouncy", Vector3f(0f, 5f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f) { restitution = 1f }
        val dead = body("Dead", Vector3f(20f, 5f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f)

        var bouncyMax = 0f
        var deadMax = 0f
        repeat(150) {
            physics.step(dt)
            if (it > 60) {
                bouncyMax = maxOf(bouncyMax, y(bouncy))
                deadMax = maxOf(deadMax, y(dead))
            }
        }

        assertTrue(bouncyMax > 2f, "bouncy rebound height $bouncyMax")
        assertTrue(deadMax < 1f, "dead rebound height $deadMax")
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun physicsMaterial_Friction_SlowsSlidingBody(backend: PhysicsBackend) {
        use(backend)
        body("Ground", Vector3f(0f, -0.5f, 0f), Vector3f(500f, 0.5f, 50f), 0f) { friction = 1f }
        val rough = body("Rough", Vector3f(0f, 0.5f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f) { friction = 1f }
        val slick = body("Slick", Vector3f(0f, 0.5f, 10f), Vector3f(0.5f, 0.5f, 0.5f), 1f) { friction = 0f }
        rough.getComponent(RigidBody3D::class.java).linearVelocity = Vector3f(10f, 0f, 0f)
        slick.getComponent(RigidBody3D::class.java).linearVelocity = Vector3f(10f, 0f, 0f)

        steps(60)

        assertTrue(rough.getComponent(RigidBody3D::class.java).getWorldPosition().x <
            slick.getComponent(RigidBody3D::class.java).getWorldPosition().x - 1f)
    }

    @ParameterizedTest
    @MethodSource(CONTACTS)
    fun contactEvents_BodyLandsOnGround_ReportsSingleCollisionWithUpwardNormal(backend: PhysicsBackend) {
        use(backend)
        val recorder = Recorder().also { physics.contactListener = it }
        val ground = ground()
        val box = body("Box", Vector3f(0f, 1f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f)

        steps(120)

        assertEquals(listOf(box to ground), recorder.collisions)
        assertTrue(recorder.normals.single().y > 0.9f)
    }

    @ParameterizedTest
    @MethodSource(CONTACTS)
    fun triggers_BodyPassesThrough_ReportsEnterAndExitWithoutResponse(backend: PhysicsBackend) {
        use(backend)
        val recorder = Recorder().also { physics.contactListener = it }
        val trigger = body("Zone", Vector3f(0f, 5f, 0f), Vector3f(2f, 1f, 2f), 0f) { isTrigger = true }
        val ball = body("Ball", Vector3f(0f, 9f, 0f), Vector3f(0.25f, 0.25f, 0.25f), 1f)

        steps(120)

        assertEquals(listOf(trigger to ball), recorder.entered)
        assertEquals(listOf(trigger to ball), recorder.exited)
        assertTrue(y(ball) < 4f, "ball must fall through the trigger, y=${y(ball)}")
        assertTrue(recorder.collisions.isEmpty())
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun triggers_RaycastsIgnoreTriggerBodies(backend: PhysicsBackend) {
        use(backend)
        body("Zone", Vector3f(0f, 5f, 0f), Vector3f(2f, 1f, 2f), 0f) { isTrigger = true }

        assertNull(physics.raycast(Vector3f(0f, 10f, 0f), Vector3f(0f, -10f, 0f)))
    }

    @ParameterizedTest
    @MethodSource(CONTACTS)
    fun triggers_RemovedObjectInsideTrigger_ReportsExit(backend: PhysicsBackend) {
        use(backend)
        val recorder = Recorder().also { physics.contactListener = it }
        val trigger = body("Zone", Vector3f(0f, 0f, 0f), Vector3f(5f, 5f, 5f), 0f) { isTrigger = true }
        physics.setGravity(Vector3f())
        val box = body("Box", Vector3f(0f, 0f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f)
        steps(2)

        physics.remove(box)

        assertEquals(listOf(trigger to box), recorder.exited)
    }

    @ParameterizedTest
    @MethodSource(CONTACTS)
    fun contactEvents_Landing_ReportsPointOnTheGround(backend: PhysicsBackend) {
        use(backend)
        val recorder = Recorder().also { physics.contactListener = it }
        ground()
        body("Box", Vector3f(0f, 3f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 2f)

        steps(120)

        assertEquals(0f, recorder.points.single().y, 0.1f)
        // Bullet reports 0 (its impulse is solved after the event); Jolt an estimate, see JoltPhysics3DTest
        assertTrue(recorder.impulses.single() >= 0f, "impulse ${recorder.impulses.single()}")
    }

    @ParameterizedTest
    @MethodSource(CONTACTS)
    fun contactEvents_RestingBodySleepsAndWakes_DoesNotReportASecondStart(backend: PhysicsBackend) {
        use(backend)
        val recorder = Recorder().also { physics.contactListener = it }
        ground()
        val box = body("Box", Vector3f(0f, 0.5f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f)
        steps(300) // long enough for both engines to put the box to sleep

        box.getComponent(RigidBody3D::class.java).linearVelocity = Vector3f(0.5f, 0f, 0f)
        steps(30)

        assertEquals(1, recorder.collisions.size)
    }

    @ParameterizedTest
    @MethodSource(CONTACTS)
    fun contactEvents_KinematicBodyOnStaticGround_ReportsCollision(backend: PhysicsBackend) {
        use(backend)
        val recorder = Recorder().also { physics.contactListener = it }
        val ground = ground()
        val platform = body("Platform", Vector3f(0f, 0.45f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f) { bodyType = BodyType.Kinematic }

        steps(5)

        assertEquals(listOf(platform to ground), recorder.collisions)
    }

    @ParameterizedTest
    @MethodSource(CONTACTS)
    fun contactEvents_MassChangeRebuild_KeepsTheContact(backend: PhysicsBackend) {
        use(backend)
        val recorder = Recorder().also { physics.contactListener = it }
        ground()
        val box = body("Box", Vector3f(0f, 0.5f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f)
        steps(30)

        box.getComponent(RigidBody3D::class.java).mass = 3f
        physics.add(box)
        steps(30)

        assertEquals(1, recorder.collisions.size)
    }

    @ParameterizedTest
    @MethodSource(CONTACTS)
    fun triggers_BodySleepingInsideTrigger_DoesNotExit(backend: PhysicsBackend) {
        use(backend)
        val recorder = Recorder().also { physics.contactListener = it }
        ground()
        val zone = body("Zone", Vector3f(0f, 1f, 0f), Vector3f(3f, 1f, 3f), 0f) { isTrigger = true }
        val box = body("Box", Vector3f(0f, 0.5f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f)

        steps(300)

        assertEquals(listOf(zone to box), recorder.entered)
        assertTrue(recorder.exited.isEmpty(), "exits ${recorder.exited}")
    }

    @ParameterizedTest
    @MethodSource(CONTACTS)
    fun triggers_DynamicTrigger_IsHeldInPlace(backend: PhysicsBackend) {
        use(backend)
        val zone = body("Zone", Vector3f(0f, 5f, 0f), Vector3f(1f, 1f, 1f), 1f) { isTrigger = true }

        steps(60)

        assertEquals(5f, y(zone), 1e-3f)
    }

    @ParameterizedTest
    @MethodSource(CONTACTS)
    fun triggers_RemovedTrigger_ReportsNoExit(backend: PhysicsBackend) {
        use(backend)
        val recorder = Recorder().also { physics.contactListener = it }
        physics.setGravity(Vector3f())
        val zone = body("Zone", Vector3f(), Vector3f(5f, 5f, 5f), 0f) { isTrigger = true }
        val box = body("Box", Vector3f(), Vector3f(0.5f, 0.5f, 0.5f), 1f)
        steps(2)
        assertEquals(listOf(zone to box), recorder.entered)

        physics.remove(zone)
        steps(2)

        assertTrue(recorder.exited.isEmpty())
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun stats_ActiveBodyCount_CountsAwakeMovingBodiesOnly(backend: PhysicsBackend) {
        use(backend)
        ground()
        body("Box", Vector3f(0f, 2f, 0f), Vector3f(0.5f, 0.5f, 0.5f), 1f)
        assertEquals(2, physics.rigidBodyCount)
        steps(1)
        assertEquals(1, physics.activeBodyCount)

        steps(300) // both engines put a resting box to sleep well within 5 s

        assertEquals(0, physics.activeBodyCount)
    }

    private fun thinWallScenario(useCCD: Boolean): Float {
        physics.setGravity(Vector3f())
        body("Wall", Vector3f(20f, 0f, 0f), Vector3f(0.05f, 5f, 5f), 0f)
        val board = body("Board", Vector3f(0f, 0f, 0f), Vector3f(0.4f, 0.05f, 0.1f), 1f) { this.useCCD = useCCD }
        board.getComponent(RigidBody3D::class.java).linearVelocity = Vector3f(150f, 0f, 0f)
        steps(40)
        return board.getComponent(RigidBody3D::class.java).getWorldPosition().x
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun ccd_FastBodyAgainstThinWall_DoesNotTunnel(backend: PhysicsBackend) {
        use(backend)
        assertTrue(thinWallScenario(useCCD = true) < 20f)
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun ccd_Disabled_FastBodyTunnelsThroughThinWall(backend: PhysicsBackend) {
        use(backend)
        assertFalse(thinWallScenario(useCCD = false) < 20f)
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun ccd_SkateboardSizedBodyAtHighSpeed_StopsAtThinWall(backend: PhysicsBackend) {
        use(backend)
        physics.setGravity(Vector3f())
        body("Wall", Vector3f(20f, 0f, 0f), Vector3f(0.05f, 5f, 5f), 0f)
        // Same proportions as the Skateboard prefab: a 0.0017 scale on a collider 500x larger than the real size
        val board = body("Board", Vector3f(0f, 0f, 0f), Vector3f(200f, 10f, 50f), 1.8f, scale = 0.0017f) { useCCD = true }
        board.getComponent(RigidBody3D::class.java).linearVelocity = Vector3f(60f, 0f, 0f)

        steps(60)

        assertTrue(board.getComponent(RigidBody3D::class.java).getWorldPosition().x < 20f)
    }
}
