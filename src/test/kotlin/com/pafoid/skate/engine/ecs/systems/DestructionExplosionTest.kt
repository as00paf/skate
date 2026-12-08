package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.DestructibleDamaged
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.destruction.DAMAGE_TYPE_EXPLOSION
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** PHY-29d: `DestructionService.explode` damages destructibles and pushes bodies through a sphere overlap. */
class DestructionExplosionTest {
    private val events = EventSystem()
    private val scene = Scene()
    private val manager = SystemManager()
    private val worlds = ArrayList<IPhysics3D>()
    private val damaged = mutableListOf<DestructibleDamaged>()
    private val fractured = mutableListOf<Fractured>()
    private lateinit var destruction: DestructionSystem

    @AfterEach
    fun tearDown() = worlds.forEach { it.destroy() }

    private fun box(name: String, at: Vector3f, mass: Float, type: BodyType = BodyType.Dynamic, trigger: Boolean = false) =
        GameObject(name).apply {
            addComponent(Transform(Vector3f(at)))
            addComponent(RigidBody3D(mass, type).also { it.isTrigger = trigger })
            addComponent(BoxCollider3D(Vector3f(0.25f)))
        }.also { scene.addChild(it) }

    private fun start(backend: PhysicsBackend) {
        val world = PhysicsBackends.create(backend).also { worlds += it }
        val physics = PhysicsSystem(mockk(relaxed = true), events, world)
        destruction = DestructionSystem(events, queries = { physics.queries })
        // No gravity: velocities after the blast come from the blast alone
        scene.getComponent<ScenePhysicsComponent>()?.gravity?.set(0f, 0f, 0f)
            ?: scene.addComponent(ScenePhysicsComponent().apply { gravity.set(0f, 0f, 0f) })
        events.subscribe<DestructibleDamaged> { damaged += it }
        events.subscribe<Fractured> { fractured += it }
        manager.addSystem(physics)
        manager.addSystem(destruction)
        manager.loadScene(scene)
        manager.start()
        scene.start()
        repeat(2) { manager.update(1f / 60f) }
    }

    private fun velocityOf(go: GameObject) = go.getComponent<RigidBody3D>()!!.linearVelocity

    /** An explosive barrel (PHY-56): breaks into nothing and sets off an explosion. */
    private fun barrel(name: String, at: Vector3f, integrity: Float = 100f, radius: Float = 4f, damage: Float = 200f, impulse: Float = 8f) =
        box(name, at, 0f, BodyType.Static).also {
            it.addComponent(
                DestructibleComponent(
                    mode = DestructionMode.REMOVE, integrity = integrity,
                    explosionRadius = radius, explosionDamage = damage, explosionImpulse = impulse,
                ),
            )
        }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun ExplosiveProp_BreakingDamagesNeighboursAndPushesBodies(backend: PhysicsBackend) {
        val barrel = barrel("Barrel", Vector3f())
        val crate = box("Crate", Vector3f(1f, 0f, 0f), 10f)
        crate.addComponent(DestructibleComponent(mode = DestructionMode.REMOVE, integrity = 100f))
        val ball = box("Ball", Vector3f(-2f, 0f, 0f), 1f)
        start(backend)

        destruction.breakNow(barrel, Vector3f())
        repeat(2) { manager.update(1f / 60f) }

        // 200 × (1 − 1/4) = 150 breaks the crate; 8 N·s × (1 − 2/4) on 1 kg pushes the ball at 4 m/s
        assertEquals(listOf(barrel, crate), fractured.map { it.target })
        assertEquals(150f, damaged.single { it.target === crate }.amount, 1f)
        assertEquals(DAMAGE_TYPE_EXPLOSION, damaged.single { it.target === crate }.type)
        assertEquals(-4f, velocityOf(ball).x, 0.3f)
    }

    @Test
    fun ExplosiveProps_SetEachOtherOff() {
        // 200 × (1 − 2/3) ≈ 67 damage reaches the next barrel 2 m away, more than its 50 integrity
        val barrels = (0..2).map { barrel("Barrel $it", Vector3f(2f * it, 0f, 0f), integrity = 50f, radius = 3f, impulse = 0f) }
        start(PhysicsBackend.BULLET)

        destruction.breakNow(barrels[0], Vector3f())
        repeat(4) { manager.update(1f / 60f) }

        assertEquals(barrels, fractured.map { it.target })
    }

    @Test
    fun ShownBrokenOrWithoutRadius_NoExplosion() {
        val shown = barrel("Shown", Vector3f())
        val dud = barrel("Dud", Vector3f(0f, 0f, 3f), radius = 0f)
        val crate = box("Crate", Vector3f(1f, 0f, 1f), 10f)
        crate.addComponent(DestructibleComponent(mode = DestructionMode.REMOVE, integrity = 100f))
        start(PhysicsBackend.BULLET)

        assertFalse(dud.getComponent<DestructibleComponent>()!!.explodes)
        destruction.showBroken(shown)
        destruction.breakNow(dud, Vector3f(0f, 0f, 3f))
        repeat(2) { manager.update(1f / 60f) }

        assertEquals(listOf(dud), fractured.map { it.target })
        assertTrue(damaged.none { it.target === crate })
        assertEquals(100f, crate.getComponent<DestructibleComponent>()!!.integrity)
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun Explode_NearCrateBreaksFarCrateIsScratched(backend: PhysicsBackend) {
        val near = box("Near", Vector3f(1f, 0f, 0f), 10f)
        near.addComponent(DestructibleComponent(mode = DestructionMode.REMOVE, integrity = 100f))
        val far = box("Far", Vector3f(0f, 0f, 3f), 10f)
        far.addComponent(DestructibleComponent(mode = DestructionMode.REMOVE, integrity = 100f))
        start(backend)

        val hit = destruction.explode(Vector3f(), radius = 4f, damage = 200f, impulse = 0f)
        manager.update(1f / 60f)

        assertEquals(listOf(near, far), hit, "nearest first")
        // 200 × (1 − 1/4) = 150 breaks the near crate; 200 × (1 − 3/4) = 50 leaves the far one at 50
        assertEquals(150f, damaged.first { it.target === near }.amount, 1f)
        assertEquals(DAMAGE_TYPE_EXPLOSION, damaged.first().type)
        assertEquals(listOf(near), fractured.map { it.target })
        assertEquals(50f, far.getComponent<DestructibleComponent>()!!.integrity, 1f)
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun Explode_PushesDynamicBodiesAwayAndLeavesStaticOnesAlone(backend: PhysicsBackend) {
        val right = box("Right", Vector3f(2f, 0f, 0f), 1f)
        val left = box("Left", Vector3f(-1f, 0f, 0f), 1f)
        val wall = box("Wall", Vector3f(0f, 0f, 2f), 0f, BodyType.Static)
        val outside = box("Outside", Vector3f(0f, 0f, -6f), 1f)
        start(backend)

        val hit = destruction.explode(Vector3f(), radius = 4f, damage = 0f, impulse = 8f)
        manager.update(1f / 60f)

        // 8 N·s × (1 − 2/4) on 1 kg: 4 m/s to the right; 8 × (1 − 1/4): 6 m/s to the left
        assertEquals(4f, velocityOf(right).x, 0.3f)
        assertEquals(-6f, velocityOf(left).x, 0.4f)
        assertTrue(velocityOf(outside).length() < 1e-3f)
        assertEquals(setOf(right, left), hit.toSet(), "the static wall takes no push and no damage")
        assertTrue(wall in scene.children)
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#core")
    fun Explode_TriggersAreNotHitAndCharactersArePushed(backend: PhysicsBackend) {
        val zone = box("Zone", Vector3f(1f, 0f, 0f), 0f, BodyType.Static, trigger = true)
        zone.addComponent(DestructibleComponent(mode = DestructionMode.REMOVE))
        val walker = GameObject("Walker").apply {
            addComponent(Transform(Vector3f(0f, 0f, 1f)))
            addComponent(CharacterBody3D())
        }.also { scene.addChild(it) }
        start(backend)

        val hit = destruction.explode(Vector3f(0f, 0.5f, 0f), radius = 3f, damage = 500f, impulse = 70f * 3f)

        assertEquals(listOf(walker), hit)
        assertEquals(100f, zone.getComponent<DestructibleComponent>()!!.integrity)
        val v = walker.getComponent<CharacterBody3D>()!!.linearVelocity
        assertTrue(v.z > 0.5f, "pushed away from the blast: $v")
    }

    @Test
    fun Explode_WithoutQueriesOrWithBadArguments_DoesNothing() {
        val noWorld = DestructionSystem(events)
        assertTrue(noWorld.explode(Vector3f(), 5f, 100f, 10f).isEmpty())

        start(PhysicsBackend.BULLET)
        box("Crate", Vector3f(1f, 0f, 0f), 1f)
        assertTrue(destruction.explode(Vector3f(), 0f, 100f, 10f).isEmpty())
        assertTrue(destruction.explode(Vector3f(), Float.NaN, 100f, 10f).isEmpty())
        assertTrue(destruction.explode(Vector3f(), 5f, -1f, 10f).isEmpty())
        assertFalse(damaged.isNotEmpty())
    }
}
