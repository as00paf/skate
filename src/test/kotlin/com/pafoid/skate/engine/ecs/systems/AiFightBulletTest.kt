package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavAgentMode
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.DiedEvent
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Enemy AIs in a real fight (GPL-74 §8, 74c): Bullet physics, the Navigation baked at Play, the enemies driven only by
 * their brains through their Nav Agents and the character controller, attacking through the combat and health
 * systems. The player is a dummy: a standing hitbox with a Health.
 */
class AiFightBulletTest {

    private var world: IPhysics3D? = null
    private val dt = 1f / 60f
    private val events = EventSystem()

    @AfterEach
    fun tearDown() {
        world?.destroy()
    }

    private fun box(name: String, center: Vector3f, half: Vector3f) = GameObject(name)
        .addComponent(Transform(center))
        .addComponent(RigidBody3D(0f, BodyType.Static))
        .addComponent(BoxCollider3D(half))

    private fun dummyPlayer(at: Vector3f, hp: Float) = GameObject("Player")
        .addComponent(Transform(Vector3f(at)))
        .addComponent(PlayerController())
        .addComponent(HealthComponent(max = hp))
        .also { it.addChild(box("Hitbox", Vector3f(0f, 0.9f, 0f), Vector3f(0.3f, 0.9f, 0.3f))) }

    private fun enemy(name: String, at: Vector3f, tuning: AiProfile, attack: AttackComponent) = GameObject(name)
        .addComponent(Transform(Vector3f(at)))
        .addComponent(CharacterBody3D())
        .addComponent(InputStateComponent(source = InputSource.AI))
        .addComponent(PlayerController())
        .addComponent(GroundStateComponent())
        .addComponent(LocomotionComponent())
        .addComponent(NavAgentComponent(mode = NavAgentMode.CHARACTER, stoppingDistance = 0.5f))
        .addComponent(HealthComponent(max = 100f))
        .addComponent(AiComponent(tuning = tuning))
        .also { it.addChild(GameObject("Weapon").addComponent(Transform()).addComponent(attack)) }

    private fun arena(vararg objects: GameObject): Pair<SystemManager, Scene> {
        val physicsWorld = PhysicsBackends.create(PhysicsBackend.BULLET).also { world = it }
        val physics = PhysicsSystem(mockk(relaxed = true), null, physicsWorld)
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val navigation = NavigationSystem { physics.queries }
        val combat = CombatSystem(events) { physics.queries }
        val manager = SystemManager().apply {
            addSystem(TransformSystem())
            addSystem(physics)
            addSystem(PhysicsFrameSystem(physics))
            addSystem(GroundProbeSystem(physics.groundQueries))
            addSystem(combat)
            addSystem(HealthSystem(events))
            addSystem(navigation)
            addSystem(AiSystem(events, navigation, combat, { physics.queries }))
            addSystem(NavAgentSystem(navigation))
            addSystem(LocomotionSystem(cameras, null, events))
            addSystem(CharacterMotionSystem())
            start()
        }
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            addChild(box("Floor", Vector3f(0f, -0.5f, 0f), Vector3f(15f, 0.5f, 15f)))
            addChild(GameObject("Navigation").addComponent(Transform(Vector3f(0f, 1f, 0f)))
                .addComponent(NavigationComponent(size = Vector3f(24f, 8f, 24f))))
            objects.forEach { addChild(it) }
        }
        manager.loadScene(scene)
        scene.isRunning = true
        return manager to scene
    }

    @Test
    fun AShooter_SpotsTheDummyPlayer_AndKillsIt() {
        val died = ArrayList<DiedEvent>()
        events.subscribe<DiedEvent> { died += it }
        val player = dummyPlayer(Vector3f(0f, 0f, 8f), hp = 30f)
        val gun = AttackComponent(kind = AttackKind.RANGED, range = 40f, damage = 10f, cooldown = 0.25f, height = 1.4f)
        val shooter = enemy("Shooter", Vector3f(0f, 0.05f, -6f), AiProfile(reactionTime = 0.3f, preferredRange = 12f, aimError = 1f, burstShots = 3, burstPause = 0.5f), gun)
        val (manager, _) = arena(player, shooter)
        val ai = shooter.getComponent<AiComponent>()!!
        val states = LinkedHashSet<AiState>()
        var steps = 0
        while (died.isEmpty() && steps++ < (15f / dt).toInt()) {
            manager.update(dt)
            states += ai.state
        }
        val health = player.getComponent<HealthComponent>()!!
        assertTrue(health.dead, "killed within 15 s: health ${health.current}, states $states")
        assertSame(shooter, died.single().killer)
        assertTrue(states.containsAll(listOf(AiState.ALERT, AiState.ATTACK)), "$states")
        manager.update(dt)
        manager.update(dt)
        assertNull(ai.target, "a dead player is no target")
    }

    @Test
    fun AShooter_HitsAPlayerMadeOfACharacterBody() {
        val player = GameObject("Player")
            .addComponent(Transform(Vector3f(0f, 0.05f, 8f)))
            .addComponent(CharacterBody3D())
            .addComponent(GroundStateComponent())
            .addComponent(PlayerController())
            .addComponent(HealthComponent(max = 1000f))
        val gun = AttackComponent(kind = AttackKind.RANGED, range = 40f, damage = 10f, cooldown = 0.25f, height = 1.4f)
        val shooter = enemy("Shooter", Vector3f(0f, 0.05f, -6f), AiProfile(reactionTime = 0.3f, aimError = 0.5f), gun)
        val (manager, _) = arena(player, shooter)
        val health = player.getComponent<HealthComponent>()!!
        var steps = 0
        while (health.current >= health.max && steps++ < (8f / dt).toInt()) manager.update(dt)
        val ai = shooter.getComponent<AiComponent>()!!
        assertTrue(health.current < health.max, "a character capsule is seen and shot: state ${ai.state}, sees ${ai.seesTarget}")
    }

    @Test
    fun ARusher_RunsRoundACoverBox_ReachesThePlayer_ThenDies_AndIsRemovedFiveSecondsLater() {
        val cover = box("Cover", Vector3f(0f, 0.5f, 0f), Vector3f(2f, 0.5f, 0.3f))
        val player = dummyPlayer(Vector3f(0f, 0f, 4f), hp = 1000f)
        val fists = AttackComponent(kind = AttackKind.MELEE, range = 1.5f, radius = 0.4f, damage = 5f, cooldown = 0.5f, height = 1.2f)
        val rusher = enemy("Rusher", Vector3f(0f, 0.05f, -4f), AiProfile(reactionTime = 0.2f), fists)
        val (manager, scene) = arena(cover, player, rusher)
        val ai = rusher.getComponent<AiComponent>()!!
        val body = CharacterBodies.of(rusher)!!
        var throughCover = false
        var closest = Float.MAX_VALUE
        var steps = 0
        val hurt = player.getComponent<HealthComponent>()!!
        while (hurt.current >= hurt.max && steps++ < (12f / dt).toInt()) {
            manager.update(dt)
            val p = body.getWorldPosition()
            if (abs(p.x) < 2f && abs(p.z) < 0.3f) throughCover = true
            closest = minOf(closest, sqrt(p.x * p.x + (p.z - 4f) * (p.z - 4f)))
        }
        assertTrue(hurt.current < hurt.max, "the rusher reached the player and hit it: closest ${"%.2f".format(closest)} m, state ${ai.state}")
        assertTrue(closest <= 1.6f, "within reach: $closest")
        assertFalse(throughCover, "it went round the cover box")

        events.publish(HitEvent(player, rusher, 500f, "physical", Vector3f(), Vector3f()))
        manager.update(dt)
        assertEquals(AiState.DEAD, ai.state)
        repeat((4.8f / dt).toInt()) { manager.update(dt) }
        assertSame(scene, rusher.parent, "still lying there before 5 s")
        repeat(20) { manager.update(dt) }
        assertNull(rusher.parent, "removed 5 s after its death")
    }
}
