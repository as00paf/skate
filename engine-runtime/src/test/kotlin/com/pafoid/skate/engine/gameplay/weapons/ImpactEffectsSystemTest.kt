package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.systems.CombatSystem
import com.pafoid.skate.engine.ecs.systems.ParticleSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.ProjectileSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.ecs.systems.WeaponSystem
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.render.marks.HoleTexture
import com.pafoid.skate.engine.render.marks.MarkKind
import com.pafoid.skate.engine.render.marks.SurfaceHoleVertices
import com.pafoid.skate.engine.requireComponent
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Real shots along +Z at a target 5 m away, on Bullet. */
class ImpactEffectsSystemTest {
    private val events = EventSystem()
    private val scene = Scene()
    private val manager = SystemManager()
    private val effects = ImpactEffectsSystem(events, maxLive = 3)
    private val impacts = ArrayList<WeaponImpact>()
    private var world: IPhysics3D? = null
    private val shooter = GameObject("Shooter").addComponent(Transform()).addComponent(CharacterBody3D())
        .addComponent(WeaponHolderComponent(mutableListOf("pistol"), eyeHeight = 1f)).also(scene::addChild)

    @AfterEach
    fun tearDown() {
        world?.destroy()
    }

    private fun box(at: Vector3f, surface: String, type: BodyType = BodyType.Static) = GameObject("Box")
        .addComponent(Transform(at)).addComponent(RigidBody3D(if (type == BodyType.Dynamic) 10f else 0f, type))
        .addComponent(BoxCollider3D(Vector3f(1f, 2f, 0.5f)))
        .addComponent(RenderComponent(material = Material(surface = surface))).also(scene::addChild)

    private fun start() {
        val physics = PhysicsSystem(
            mockk(relaxed = true), events, PhysicsBackends.create(PhysicsBackend.BULLET).also { world = it },
        )
        val library = WeaponLibrary().apply { define(WeaponSet(listOf(PISTOL))) }
        val combat = CombatSystem(events) { physics.queries }
        scene.addComponent(ScenePhysicsComponent().apply { gravity.set(0f, 0f, 0f) })
        events.subscribe<WeaponImpact> { impacts += it }
        listOf(
            TransformSystem(), physics, combat, WeaponSystem(events, { physics.queries }, library, combat),
            ProjectileSystem(events) { physics.queries }, effects, ParticleSystem(),
        ).forEach(manager::addSystem)
        manager.loadScene(scene)
        manager.start()
        scene.start()
        frames(2)
    }

    private fun frames(n: Int) = repeat(n) { manager.update(1f / 60f) }

    private fun fire() {
        shooter.requireComponent<WeaponHolderComponent>().requestFire()
        frames(2)
    }

    private fun bursts() = scene.children.filter { it.name.startsWith("Impact:") }

    private fun holes() = scene.surfaceMarks.segmentCount(MarkKind.HOLE)

    private fun cellOfFirstHole(): HoleTexture {
        val vertices = scene.surfaceMarks.ring(MarkKind.HOLE).vertices
        val corners = (0..3).map { it * SurfaceHoleVertices.FLOATS_PER_VERTEX + SurfaceHoleVertices.TEXTURE_OFFSET }
        val u = corners.minOf { vertices[it] }
        val v = corners.minOf { vertices[it + 1] }
        return HoleTexture.entries.minBy { (it.u - u) * (it.u - u) + (it.v - v) * (it.v - v) }
    }

    private fun shotAt(surface: String): Pair<ParticleEmitter, HoleTexture> {
        box(Vector3f(0f, 1f, 5f), surface)
        start()
        fire()
        assertEquals(surface, impacts.single().surface)
        assertEquals(1, holes())
        return bursts().single().requireComponent<ParticleEmitter>() to cellOfFirstHole()
    }

    private fun check(effect: ImpactEffect, shot: Pair<ParticleEmitter, HoleTexture>) {
        assertEquals(effect.particles.startColor, shot.first.startColor)
        assertEquals(effect.particles.additive, shot.first.additive)
        assertEquals(effect.particles.count, shot.first.burstCount)
        assertEquals(effect.hole, shot.second)
    }

    @Test
    fun AShotAtWood_GivesWoodChipsAndAWoodHole() = check(ImpactEffects.WOOD, shotAt("wood"))

    @Test
    fun AShotAtMetal_GivesSparksAndAMetalHole() = check(ImpactEffects.METAL, shotAt("metal"))

    @Test
    fun AShotAtConcrete_GivesDustAndAConcreteHole() = check(ImpactEffects.CONCRETE, shotAt("concrete"))

    @Test
    fun WoodMetalAndConcrete_HaveTheirOwnPresetAndHole_AndEverySurfaceHasAnEffect() {
        val three = listOf("wood", "metal", "concrete").map(ImpactEffects::of)
        assertEquals(3, three.map { it.particles }.toSet().size)
        assertEquals(listOf(HoleTexture.WOOD, HoleTexture.METAL, HoleTexture.CONCRETE), three.map { it.hole })
        assertEquals(ImpactEffects.WOOD, ImpactEffects.of("Plywood"))
        assertEquals(ImpactEffects.DEFAULT, ImpactEffects.of("my_surface"))
        for (soft in listOf("water", "sand", "snow", "mud", "grass")) assertNull(ImpactEffects.of(soft).hole, soft)
        assertTrue(ImpactEffects.aliases.values.all(ImpactEffects.effects::containsKey))
    }

    @Test
    fun ParticlesLeaveTheWall_BackTowardTheShooter() {
        shotAt("concrete")
        val emitter = bursts().single().requireComponent<ParticleEmitter>()
        val pool = emitter.runtime.pool
        assertEquals(ImpactEffects.CONCRETE.particles.count, pool.count)
        assertTrue((0 until pool.count).all { pool.velZ[it] < 0f && pool.posZ[it] < 4.51f })
    }

    private fun shotAtACharacter(character: GameObject) {
        scene.addChild(character)
        start()
        fire()
        assertEquals(character, impacts.single().target)
        assertEquals(0, holes())
        assertEquals(emptyList<GameObject>(), bursts())
    }

    private fun enemy() = GameObject("Enemy").addComponent(Transform(Vector3f(0f, 0f, 5f)))

    @Test
    fun ACharacterWithACharacterBody_ShowsNothing() = shotAtACharacter(enemy().addComponent(CharacterBody3D()))

    @Test
    fun ACharacterWithoutACharacterBody_ShowsNothing() = shotAtACharacter(
        enemy().addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(Vector3f(1f, 2f, 0.5f)))
            .addComponent(RagdollComponent()),
    )

    @Test
    fun ALooseCrate_GivesParticlesWithoutAHole() {
        box(Vector3f(0f, 1f, 5f), "wood", BodyType.Dynamic)
        start()
        fire()
        assertEquals("Impact:wood", bursts().single().name)
        assertEquals(0, holes())
    }

    @Test
    fun BurstsAreCapped_HolesAreNot_AndLeavingPlayDropsTheBursts() {
        val wall = box(Vector3f(0f, 1f, 5f), "metal")
        start()
        repeat(5) {
            val point = Vector3f(it.toFloat(), 1f, 4.5f)
            events.publish(WeaponImpact(shooter, "pistol", wall, point, Vector3f(0f, 0f, -1f), "metal"))
        }
        frames(1)
        assertEquals(3, effects.liveCount)
        assertEquals(5, holes())

        frames(60)
        assertEquals(0, effects.liveCount)

        fire()
        scene.isRunning = false
        frames(1)
        assertEquals(emptyList<GameObject>(), bursts())
    }

    @Test
    fun HolesArePrepared_WhenPlayStartsWithAWeaponInTheScene() {
        start()
        assertTrue(scene.surfaceMarks.holesRequested)
        assertNotNull(scene.surfaceMarks.ring(MarkKind.HOLE).vertices.firstOrNull())

        val unarmed = Scene().also { it.start() }
        ImpactEffectsSystem(events).apply { init(unarmed) }.update(0f)
        assertFalse(unarmed.surfaceMarks.holesRequested)
    }

    private companion object {
        val PISTOL = WeaponDefinition("pistol", damage = 20f, range = 50f, drawSeconds = 0f)
    }
}
