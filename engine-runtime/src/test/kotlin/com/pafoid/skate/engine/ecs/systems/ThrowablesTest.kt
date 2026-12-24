package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.AreaEffectComponent
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.ProjectileComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.gameplay.weapons.AreaDefinition
import com.pafoid.skate.engine.gameplay.weapons.FlashDefinition
import com.pafoid.skate.engine.gameplay.weapons.FlashWentOff
import com.pafoid.skate.engine.gameplay.weapons.ProjectileContact
import com.pafoid.skate.engine.gameplay.weapons.ProjectileDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.cos
import kotlin.math.sin

class ThrowablesTest {
    private val events = EventSystem()
    private val scene = Scene()
    private val manager = SystemManager()
    private var world: IPhysics3D? = null
    private var frame = 0
    private var throwFrame = 0
    private val blastFrames = ArrayList<Int>()
    private val blasts = ArrayList<Exploded>()
    private val whiteOuts = ArrayList<Pair<Float, Float>>()
    private var view = LookFrom(Vector3f(0f, 1.6f, 0f), Vector3f(0f, 0f, 1f))

    @AfterEach
    fun tearDown() {
        world?.destroy()
    }

    private fun box(name: String, at: Vector3f, half: Vector3f, type: BodyType = BodyType.Static) =
        GameObject(name).addComponent(Transform(Vector3f(at)))
            .addComponent(RigidBody3D(if (type == BodyType.Static) 0f else 10f, type))
            .addComponent(BoxCollider3D(half)).also { scene.addChild(it) }

    private fun character(name: String, at: Vector3f) = GameObject(name).addComponent(Transform(Vector3f(at)))
        .addComponent(CharacterBody3D()).addComponent(HealthComponent(max = 100f)).also { scene.addChild(it) }

    private fun thrower(weapon: String) = character("Thrower", Vector3f())
        .addComponent(WeaponHolderComponent(mutableListOf(weapon)))

    private fun start(backend: PhysicsBackend) {
        box("Floor", Vector3f(0f, -0.5f, 0f), Vector3f(30f, 0.5f, 30f))
        val physics = PhysicsSystem(mockk(relaxed = true), events, PhysicsBackends.create(backend).also { world = it })
        val library = WeaponLibrary { error(it) }.apply { define(WeaponSet(WEAPONS)) }
        val combat = CombatSystem(events) { physics.queries }
        scene.addComponent(ScenePhysicsComponent().apply { gravity.set(0f, 0f, 0f) })
        events.subscribe<Exploded> {
            blasts += it
            blastFrames += frame
        }
        listOf(
            TransformSystem(), physics, combat, WeaponSystem(events, { physics.queries }, library, combat),
            ProjectileSystem(events) { physics.queries }, AreaEffectSystem(events) { physics.queries },
            FlashSystem(events, { physics.queries }, { view }) { strength, seconds ->
                whiteOuts += strength to seconds
            },
            HealthSystem(events),
        ).forEach(manager::addSystem)
        manager.loadScene(scene)
        manager.start()
        scene.start()
        frames(2)
    }

    private fun frames(n: Int) = repeat(n) {
        frame++
        manager.update(DT)
    }

    private fun throwIt(thrower: GameObject) {
        thrower.requireComponent<WeaponHolderComponent>().requestFire()
        frames(1)
        throwFrame = frame
    }

    private fun flying(): GameObject? =
        scene.children.firstOrNull { it.getComponent<ProjectileComponent>() != null && !it.isDead }

    private fun area(): GameObject? =
        scene.children.firstOrNull { it.getComponent<AreaEffectComponent>() != null && !it.isDead }

    private fun lost(go: GameObject) = 100f - go.requireComponent<HealthComponent>().current

    @ParameterizedTest
    @MethodSource(CORE)
    fun Frag_BouncesOffAWallRollsOnTheFloorAndGoesOffWithinOneStepOfItsFuse(backend: PhysicsBackend) {
        val thrower = thrower("frag")
        box("Wall", Vector3f(0f, 2f, 8f), Vector3f(6f, 2f, 0.2f))
        val enemy = character("Enemy", Vector3f(1.5f, 0f, 5f))
        start(backend)

        throwIt(thrower)
        val grenade = checkNotNull(flying())
        frames(150)
        assertTrue(blasts.isEmpty(), "it waits for its fuse")
        frames(20)
        val shot = grenade.requireComponent<ProjectileComponent>()
        val rested = shot.position
        assertTrue(shot.velocity.length() < 0.6f, "slows down: ${shot.velocity}")
        assertEquals(0.06f, rested.y, 0.02f, "on the floor")
        assertTrue(rested.z < 7.8f, "came back from the wall: $rested")
        frames(30)

        val fuseFrames = FRAG_FUSE / DT
        assertEquals(1, blasts.size)
        assertEquals(fuseFrames, (blastFrames.single() - throwFrame).toFloat(), 1f)
        assertTrue(blasts.single().surface.isNotEmpty(), "marks the ground it lies on")
        assertTrue(lost(enemy) > 10f, "lost ${lost(enemy)}")
        assertEquals(null, flying())
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun Frag_ThrownAgainstAWallAtArmsLengthStaysOnThisSide(backend: PhysicsBackend) {
        val thrower = thrower("frag")
        box("Wall", Vector3f(0f, 2f, 0.6f), Vector3f(6f, 2f, 0.05f))
        start(backend)

        throwIt(thrower)
        frames(120)

        val at = checkNotNull(flying()).requireComponent<ProjectileComponent>().position
        assertTrue(at.z < 0.55f, "$at")
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun Frag_ThrownAlongAWallAtAnyAngleNeverPassesIt(backend: PhysicsBackend) {
        val thrower = thrower("frag")
        box("Wall", Vector3f(0.4f, 2f, 10f), Vector3f(0.05f, 2f, 12f))
        start(backend)
        for (degrees in listOf(1f, 2f, 4f, 8f, 15f, 30f, 60f)) {
            val shot = ProjectileComponent(gravityScale = 1f, splashRadius = 1f)
            shot.owner = thrower
            shot.spec = ProjectileDefinition(contact = ProjectileContact.BOUNCE, fuseSeconds = 9f)
            shot.position.set(0f, 1.5f, 0.5f)
            val angle = Math.toRadians(degrees.toDouble())
            shot.velocity.set(sin(angle).toFloat(), 0f, cos(angle).toFloat()).mul(16f)
            scene.addChild(GameObject("Shot $degrees").addComponent(Transform()).addComponent(shot))
        }
        repeat(90) {
            frames(1)
            scene.children.forEach { go ->
                go.getComponent<ProjectileComponent>()?.position?.let {
                    if (it.z < 21f) assertTrue(it.x < 0.35f && it.y > 0f, "${go.name} at $it on frame $frame")
                }
            }
        }
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun C4_SticksFollowsWhatItIsOnAndWaitsForItsTrigger(backend: PhysicsBackend) {
        val thrower = thrower("c4")
        val door = box("Door", Vector3f(0f, 2f, 3f), Vector3f(2f, 2f, 0.1f), BodyType.Kinematic)
        start(backend)

        throwIt(thrower)
        frames(900)
        val charge = checkNotNull(flying()).requireComponent<ProjectileComponent>()
        assertTrue(blasts.isEmpty(), "15 s later it still waits, past its lifetime in the air")
        assertEquals(2.9f, charge.position.z, 0.02f)
        val stuckAt = Vector3f(charge.position)

        door.requireComponent<Transform>().translation.x = 1f
        frames(2)
        assertEquals(stuckAt.x + 1f, charge.position.x, 0.02f, "rides on the door")

        thrower.requireComponent<WeaponHolderComponent>().requestDetonate()
        frames(1)
        assertEquals(1, blasts.size)
        assertTrue(blasts.single().normal.distance(0f, 0f, -1f) < 0.05f, "${blasts.single().normal}")
        assertEquals(null, flying())
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun C4_FallsWhenWhatItIsOnIsGoneAndSticksToTheFloor(backend: PhysicsBackend) {
        val thrower = thrower("c4")
        val crate = box("Crate", Vector3f(0f, 1.5f, 3f), Vector3f(1f, 1.5f, 0.2f))
        start(backend)
        throwIt(thrower)
        frames(60)

        crate.destroy()
        scene.removeChild(crate)
        frames(120)

        val charge = checkNotNull(flying()).requireComponent<ProjectileComponent>()
        assertEquals(0f, charge.position.y, 0.02f)
        assertTrue(blasts.isEmpty())
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun Molotov_BurnsPerSecondOnlyInsideAndInTheOpenThenEnds(backend: PhysicsBackend) {
        val thrower = thrower("molotov")
        val target = character("Target", Vector3f(0f, 0f, 5f))
        val outside = character("Outside", Vector3f(0f, 0f, 12f))
        box("Wall", Vector3f(1f, 2f, 5f), Vector3f(0.1f, 2f, 3f))
        val sheltered = character("Sheltered", Vector3f(2f, 0f, 5f))
        start(backend)

        throwIt(thrower)
        while (area() == null && frame < 200) frames(1)
        val fire = checkNotNull(area())
        assertTrue(fire.requireComponent<Transform>().translation.y < 0.05f, "it burns on the floor")
        val direct = lost(target)
        frames(61)
        assertEquals(FIRE_DPS, lost(target) - direct, 0.5f, "after one second")
        frames(180)

        assertEquals(FIRE_DPS * FIRE_SECONDS, lost(target) - direct, 0.1f, "for as long as it burns, and no more")
        assertEquals(0f, lost(outside))
        assertEquals(0f, lost(sheltered))
        assertEquals(null, area())
        assertTrue(blasts.isEmpty())
    }

    @Test
    fun AttackDamage_ScalesTheFireAMolotovLeaves() {
        val thrower = thrower("molotov").addComponent(StatsComponent(mutableListOf("attackDamage=2")))
        start(PhysicsBackend.BULLET)
        throwIt(thrower)
        while (area() == null && frame < 200) frames(1)
        assertEquals(FIRE_DPS * 2f, checkNotNull(area()).requireComponent<AreaEffectComponent>().damagePerSecond)
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun Flash_BlindsWhoeverFacesItNotOneTurnedAwayOrBehindAWall(backend: PhysicsBackend) {
        box("Wall", Vector3f(4f, 2f, 5f), Vector3f(0.1f, 2f, 3f))
        val facing = character("Facing", Vector3f(0f, 0f, 9f)).addComponent(AiComponent())
        facing.requireComponent<Transform>().rotation.y = 180f
        val away = character("Away", Vector3f(-1f, 0f, 9f)).addComponent(AiComponent())
        val hidden = character("Hidden", Vector3f(6f, 0f, 5f)).addComponent(AiComponent())
        hidden.requireComponent<Transform>().rotation.y = -90f
        start(backend)
        fun blindness(go: GameObject) = go.requireComponent<AiComponent>().brain.blindFor

        events.publish(FlashWentOff(null, Vector3f(0f, 0.2f, 5f), 20f, 4f))
        assertEquals(1f to 4f, whiteOuts.single())
        assertEquals(4f, blindness(facing), 0.1f)
        assertEquals(0f, blindness(away))
        assertEquals(0f, blindness(hidden))

        view = LookFrom(view.eye, Vector3f(0f, 0f, -1f))
        events.publish(FlashWentOff(null, Vector3f(0f, 0.2f, 5f), 20f, 4f))
        assertEquals(1, whiteOuts.size, "behind the player's back")
    }

    @ParameterizedTest
    @MethodSource(CORE)
    fun FlashAndSmoke_GoOffAtTheEndOfTheirFuse(backend: PhysicsBackend) {
        val thrower = thrower("flash").apply { requireComponent<WeaponHolderComponent>().weapons += "smoke" }
        start(backend)

        throwIt(thrower)
        frames(65)
        assertEquals(1, whiteOuts.size)

        thrower.requireComponent<WeaponHolderComponent>().requestSwitch(1)
        frames(2)
        throwIt(thrower)
        frames(130)
        assertNotNull(area())
        val cloud = checkNotNull(area()).requireComponent<AreaEffectComponent>()
        assertTrue(cloud.blocksSight && cloud.reach == 4f, "grown to ${cloud.reach}")
    }

    private companion object {
        const val CORE = "com.pafoid.skate.engine.physics3d.PhysicsBackends#core"
        const val DT = 1f / 60f
        const val FRAG_FUSE = 3f
        const val FIRE_DPS = 20f
        const val FIRE_SECONDS = 2f

        private fun thrown(id: String, projectile: ProjectileDefinition) = WeaponDefinition(
            id, kind = WeaponKind.PROJECTILE, damage = 5f, drawSeconds = 0f,
            projectile = projectile.copy(speed = 12f, gravityScale = 1f, liftDeg = 5f),
        )

        val WEAPONS = listOf(
            thrown(
                "frag",
                ProjectileDefinition(
                    contact = ProjectileContact.BOUNCE, fuseSeconds = FRAG_FUSE, splashRadius = 6f, splashDamage = 100f,
                ),
            ),
            thrown(
                "c4",
                ProjectileDefinition(
                    contact = ProjectileContact.STICK, remote = true, splashRadius = 5f, lifetime = 10f,
                ),
            ),
            thrown(
                "molotov",
                ProjectileDefinition(
                    area = AreaDefinition(radius = 3f, seconds = FIRE_SECONDS, damagePerSecond = FIRE_DPS),
                ),
            ),
            thrown(
                "flash",
                ProjectileDefinition(
                    contact = ProjectileContact.BOUNCE, fuseSeconds = 1f, flash = FlashDefinition(radius = 30f),
                ),
            ),
            thrown(
                "smoke",
                ProjectileDefinition(
                    contact = ProjectileContact.BOUNCE, fuseSeconds = 1f,
                    area = AreaDefinition(radius = 4f, growSeconds = 0.5f, blocksSight = true),
                ),
            ),
        )
    }
}
