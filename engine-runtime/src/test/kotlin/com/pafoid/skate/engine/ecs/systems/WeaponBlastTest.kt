package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.weapons.ProjectileDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponHit
import com.pafoid.skate.engine.gameplay.weapons.WeaponImpact
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/** Shots and blasts on real physics worlds, without gravity. The shooter stands at the origin and fires along +Z. */
class WeaponBlastTest {
    private val events = EventSystem()
    private val scene = Scene()
    private val manager = SystemManager()
    private var world: IPhysics3D? = null
    private val published = ArrayList<Event>()
    private lateinit var destruction: DestructionSystem

    @AfterEach
    fun tearDown() {
        world?.destroy()
    }

    private inline fun <reified T : Event> heard(): List<T> = published.filterIsInstance<T>()

    private fun box(name: String, at: Vector3f, half: Vector3f = Vector3f(0.25f), type: BodyType = BodyType.Dynamic) =
        GameObject(name).addComponent(Transform(Vector3f(at)))
            .addComponent(RigidBody3D(if (type == BodyType.Dynamic) 10f else 0f, type))
            .addComponent(BoxCollider3D(half)).also { scene.addChild(it) }

    private fun crate(name: String, at: Vector3f, integrity: Float = 40f) = box(name, at)
        .addComponent(DestructibleComponent(mode = DestructionMode.REMOVE, integrity = integrity))

    private fun wall(at: Vector3f, half: Vector3f, surface: String = SurfaceTypes.METAL.id) =
        box("Wall", at, half, BodyType.Static)
            .addComponent(RenderComponent(material = Material().apply { this.surface = surface }))

    private fun character(name: String, at: Vector3f) = GameObject(name).addComponent(Transform(Vector3f(at)))
        .addComponent(CharacterBody3D()).addComponent(HealthComponent(max = 100f)).also { scene.addChild(it) }

    private fun shooter(weapon: String) = character("Shooter", Vector3f())
        .addComponent(WeaponHolderComponent(mutableListOf(weapon), eyeHeight = 1f))

    private fun start(backend: PhysicsBackend) {
        val physics = PhysicsSystem(mockk(relaxed = true), events, PhysicsBackends.create(backend).also { world = it })
        val library = WeaponLibrary().apply { define(WeaponSet(listOf(PISTOL, LAUNCHER))) }
        val combat = CombatSystem(events) { physics.queries }
        destruction = DestructionSystem(events, queries = { physics.queries })
        scene.addComponent(ScenePhysicsComponent().apply { gravity.set(0f, 0f, 0f) })
        events.subscribe<HitEvent> { published += it }
        events.subscribe<Exploded> { published += it }
        events.subscribe<Fractured> { published += it }
        events.subscribe<WeaponImpact> { published += it }
        events.subscribe<WeaponHit> { published += it }
        listOf(
            TransformSystem(), physics, destruction, combat,
            WeaponSystem(events, { physics.queries }, library, combat),
            ProjectileSystem(events) { physics.queries }, HealthSystem(events),
        ).forEach(manager::addSystem)
        manager.loadScene(scene)
        manager.start()
        scene.start()
        frames(2)
    }

    private fun frames(n: Int) = repeat(n) { manager.update(1f / 60f) }

    private fun fire(shooter: GameObject) {
        shooter.requireComponent<WeaponHolderComponent>().requestFire()
        frames(SHOT_FRAMES)
    }

    private fun lost(go: GameObject) = 100f - go.requireComponent<HealthComponent>().current

    @ParameterizedTest
    @MethodSource(CORE)
    fun Pistol_ACrateWithoutHealthBreaksOnTheSecondShot(backend: PhysicsBackend) {
        val shooter = shooter("pistol")
        val crate = crate("Crate", Vector3f(0f, 1f, 5f))
        start(backend)

        fire(shooter)
        assertEquals(20f, crate.requireComponent<DestructibleComponent>().integrity, 1e-3f)
        assertTrue(heard<Fractured>().isEmpty())
        fire(shooter)

        assertEquals(listOf(crate), heard<Fractured>().map { it.target })
        assertEquals(listOf(crate, crate), heard<WeaponHit>().map { it.target })
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun Pistol_AShotAtAWallGivesOneImpactWithItsSurface(backend: PhysicsBackend) {
        val shooter = shooter("pistol")
        val wall = wall(Vector3f(0f, 1f, 5f), Vector3f(2f, 2f, 0.5f))
        start(backend)

        fire(shooter)

        val impact = heard<WeaponImpact>().single()
        assertEquals(shooter, impact.source)
        assertEquals("pistol", impact.weaponId)
        assertEquals(wall, impact.target)
        assertEquals(SurfaceTypes.METAL.id, impact.surface)
        assertTrue(impact.point.distance(0f, 1f, 4.5f) < TOLERANCE, "${impact.point}")
        assertTrue(impact.normal.distance(0f, 0f, -1f) < TOLERANCE, "${impact.normal}")
        assertTrue(heard<WeaponHit>().isEmpty() && heard<HitEvent>().isEmpty())
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun Pistol_AnImpactOnACharacterHasNoSurface(backend: PhysicsBackend) {
        val shooter = shooter("pistol")
        val enemy = character("Enemy", Vector3f(0f, 0f, 5f))
        start(backend)

        fire(shooter)

        assertEquals("", heard<WeaponImpact>().single().surface)
        assertEquals(20f, lost(enemy), 1e-3f)
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun Shell_HurtsCharactersBreaksPropsPushesBodiesAndNothingBehindTheWall(backend: PhysicsBackend) {
        val shooter = shooter("launcher")
        wall(Vector3f(0f, 1f, 8f), Vector3f(6f, 3f, 0.1f))
        val enemy = character("Enemy", Vector3f(2f, 0f, 7f))
        val crate = crate("Crate", Vector3f(-1.5f, 1f, 7f))
        val ball = box("Ball", Vector3f(0f, 2.5f, 7f))
        val hiddenEnemy = character("HiddenEnemy", Vector3f(1f, 0f, 9f))
        val hiddenCrate = crate("HiddenCrate", Vector3f(-1f, 1f, 9f))
        start(backend)

        fire(shooter)

        val blast = heard<Exploded>().single()
        assertEquals(shooter, blast.source)
        assertEquals("launcher", blast.weaponId)
        assertEquals(SurfaceTypes.METAL.id, blast.surface)
        assertTrue(blast.point.distance(0f, 1f, 7.9f) < TOLERANCE, "${blast.point}")
        assertTrue(blast.normal.distance(0f, 0f, -1f) < TOLERANCE, "${blast.normal}")
        assertTrue(heard<WeaponImpact>().isEmpty(), "an exploding shell gives its blast only")
        assertTrue(lost(enemy) > 20f, "enemy lost ${lost(enemy)}")
        assertTrue(enemy.requireComponent<CharacterBody3D>().linearVelocity.x > 0.1f, "enemy pushed away")
        assertEquals(listOf(crate), heard<Fractured>().map { it.target })
        assertTrue(ball.requireComponent<RigidBody3D>().linearVelocity.y > 1f, "ball pushed up")
        assertEquals(0f, lost(hiddenEnemy))
        assertEquals(40f, hiddenCrate.requireComponent<DestructibleComponent>().integrity)
        assertTrue(hiddenCrate.requireComponent<RigidBody3D>().linearVelocity.length() < TOLERANCE)
        assertEquals(setOf(enemy, crate), heard<WeaponHit>().map { it.target }.toSet())
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun Shell_ItsShooterTakesHalfTheDamage(backend: PhysicsBackend) {
        val shooter = shooter("launcher")
        val enemy = character("Enemy", Vector3f(1.5f, 0f, 0f))
        val other = character("Other", Vector3f(-1.5f, 0f, 0f))
        wall(Vector3f(0f, 1f, 2f), Vector3f(3f, 3f, 0.1f))
        start(backend)

        fire(shooter)

        val point = heard<Exploded>().single().point
        val share = { at: Vector3f -> 1f - at.distance(point) / LAUNCHER.projectile.splashRadius }
        assertEquals(80f * share(Vector3f()) * 0.5f, lost(shooter), 1f)
        assertEquals(80f * share(Vector3f(1.5f, 0f, 0f)), lost(enemy), 1f)
        assertEquals(lost(enemy), lost(other), 1f)
        assertTrue(heard<WeaponHit>().none { it.target === shooter }, "no hit marker for hurting oneself")
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun Barrel_HurtsACharacterButNotOneBehindTheWallNorBehindACrateOnly(backend: PhysicsBackend) {
        val barrel = box("Barrel", Vector3f(0f, 1f, 0f), type = BodyType.Static).addComponent(
            DestructibleComponent(
                mode = DestructionMode.REMOVE, integrity = 10f, explosionRadius = 5f, explosionDamage = 80f,
            ),
        )
        val open = character("Open", Vector3f(-3f, 0f, 0f))
        val sheltered = character("Sheltered", Vector3f(3f, 0f, 0f))
        val behindCrate = character("BehindCrate", Vector3f(0f, 0f, 3f))
        box("Heavy", Vector3f(0f, 1f, 1.5f), Vector3f(1f, 1.5f, 0.3f))
        wall(Vector3f(1.5f, 1f, 0f), Vector3f(0.1f, 2f, 2f))
        start(backend)

        destruction.breakNow(barrel, Vector3f(0f, 1f, 0f))
        frames(2)

        val blast = heard<Exploded>().single()
        assertEquals(barrel, blast.source)
        assertEquals(null, blast.attacker)
        assertTrue(lost(open) > 20f, "lost ${lost(open)}")
        assertEquals(lost(open), lost(behindCrate), 1f, "a loose crate is no shelter")
        assertEquals(0f, lost(sheltered))
    }

    private companion object {
        const val CORE = "com.pafoid.skate.engine.physics3d.PhysicsBackends#core"
        const val SHOT_FRAMES = 30
        const val TOLERANCE = 0.05f

        val PISTOL = WeaponDefinition("pistol", damage = 20f, range = 50f, drawSeconds = 0f)
        val LAUNCHER = WeaponDefinition(
            "launcher", kind = WeaponKind.PROJECTILE, damage = 60f, drawSeconds = 0f,
            projectile = ProjectileDefinition(
                speed = 28f, splashRadius = 4f, splashDamage = 80f, splashImpulse = 250f,
            ),
        )
    }
}
