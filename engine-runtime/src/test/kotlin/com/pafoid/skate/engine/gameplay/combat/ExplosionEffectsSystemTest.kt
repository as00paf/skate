package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.systems.ParticleSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.gameplay.weapons.ImpactEffects
import com.pafoid.skate.engine.gameplay.weapons.ProjectileDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.utils.WORLD_UP
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Blasts over a wooden floor at y = 0, on Bullet. */
class ExplosionEffectsSystemTest {
    private val events = EventSystem()
    private val scene = Scene()
    private val manager = SystemManager()
    private val spawned = ArrayList<String>()
    private var world: IPhysics3D? = null

    @AfterEach
    fun tearDown() {
        world?.destroy()
    }

    private fun start() {
        val physics = PhysicsSystem(
            mockk(relaxed = true), events, PhysicsBackends.create(PhysicsBackend.BULLET).also { world = it },
        )
        scene.addChild(
            GameObject("Floor").addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
                .addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(Vector3f(20f, 0.5f, 20f)))
                .addComponent(RenderComponent(material = Material(surface = "wood"))),
        )
        scene.addComponent(ScenePhysicsComponent())
        val effects = ExplosionEffectsSystem(events, weapons = { listOf(ROCKET) }, spawn = ::spawn) { physics.queries }
        listOf(TransformSystem(), physics, effects, ParticleSystem()).forEach(manager::addSystem)
        manager.loadScene(scene)
        manager.start()
        scene.start()
        frames(2)
    }

    private fun spawn(prefab: String): GameObject? {
        spawned += prefab
        if (prefab != PREFAB) return null
        return GameObject("Custom").addComponent(ParticleEmitter(duration = 0.1f, lifetimeMax = 0.2f))
    }

    private fun frames(n: Int) = repeat(n) { manager.update(1f / 60f) }

    private fun explode(at: Vector3f = Vector3f(), radius: Float = 4f, prefab: String = "") {
        events.publish(Exploded(null, null, at, Vector3f(WORLD_UP), "", radius, prefab))
        frames(1)
    }

    private fun named(name: String) = scene.children.filter { it.name == name }

    private fun bursts() =
        scene.children.map { it.name }.filter { it.startsWith("Explosion:") && it != "Explosion:light" }

    private fun emitter(name: String) = named(name).single().requireComponent<ParticleEmitter>()

    @Test
    fun ABlastOnTheGround_ShowsOneBurstPerLayer_AndALight_ThenNothingIsLeft() {
        start()
        explode()
        assertEquals(LAYERS.map { "Explosion:$it" }, bursts())
        assertEquals(1, named("Explosion:light").size)
        explode(Vector3f(5f, 0f, 0f))
        assertEquals(LAYERS.size * 2, bursts().size, "each event has its own")

        frames(240)
        assertEquals(emptyList<String>(), scene.children.map { it.name }.filter { it.startsWith("Explosion") })
    }

    @Test
    fun ABlastInTheAir_RaisesNoDust_AndFliesEveryWay() {
        start()
        explode(Vector3f(0f, 8f, 0f))
        assertEquals((LAYERS - "dust").map { "Explosion:$it" }, bursts())
        frames(2)
        val pool = emitter("Explosion:fireball").runtime.pool
        assertTrue((0 until pool.count).any { pool.velY[it] < 0f } && (0 until pool.count).any { pool.velY[it] > 0f })
    }

    @Test
    fun ABlastAboveTheGround_RaisesDustOffIt_InItsColour() {
        start()
        explode(Vector3f(1f, 0.45f, 0f))
        val dust = emitter("Explosion:dust")
        assertEquals(0f, named("Explosion:dust").single().requireComponent<Transform>().translation.y, 0.02f)
        val wood = ImpactEffects.WOOD.particles.startColor
        assertEquals(listOf(wood.x, wood.y, wood.z), dust.startColor.let { listOf(it.x, it.y, it.z) })
    }

    @Test
    fun TheEffect_GrowsWithTheBlastRadius() {
        start()
        explode(radius = 2f)
        val small = emitter("Explosion:fireball").let { listOf(it.startSize, it.endSize, it.speedMax, it.shapeRadius) }
        frames(240)
        explode(radius = 6f)
        val large = emitter("Explosion:fireball").let { listOf(it.startSize, it.endSize, it.speedMax, it.shapeRadius) }
        small.zip(large).forEach { (a, b) -> assertEquals(a * 3f, b, 1e-3f) }
    }

    @Test
    fun TheLight_FadesOutAndCastsNoShadow() {
        start()
        explode()
        val light = named("Explosion:light").single().requireComponent<PointLightComponent>()
        val first = light.intensity
        assertTrue(!light.castsShadows && first > 0f)
        frames(10)
        assertTrue(light.intensity in 0.001f..first * 0.5f, "${light.intensity}")
        frames(20)
        assertEquals(emptyList<GameObject>(), named("Explosion:light"))
    }

    @Test
    fun AWeaponsPrefab_ReplacesTheFireball_PlaysOnceAndGoes() {
        start()
        explode(prefab = PREFAB)
        assertEquals(emptyList<String>(), bursts())
        val custom = named("Custom").single()
        assertTrue(custom.getComponent<ParticleEmitter>()?.looping == false && custom.isRuntimeOnly)
        frames(30)
        assertEquals(emptyList<GameObject>(), named("Custom"))

        explode(prefab = "Missing.prefab")
        assertEquals(LAYERS.size, bursts().size, "one that cannot be loaded gives the fireball")
    }

    @Test
    fun ExplosionsAreCapped_AndLeavingPlayDropsThem() {
        start()
        repeat(20) { events.publish(Exploded(null, null, Vector3f(), Vector3f(WORLD_UP), "", 3f)) }
        frames(1)
        assertTrue(named("Explosion:fireball").size in ExplosionEffectsSystem.MAX_LIVE..19)
        scene.isRunning = false
        frames(1)
        assertEquals(emptyList<String>(), scene.children.map { it.name }.filter { it.startsWith("Explosion") })
    }

    @Test
    fun PlayWithAWeapon_PreparesBothBlendings_AndTheWeaponsPrefabs_OutOfSight() {
        scene.addChild(GameObject("Armed").addComponent(Transform()).addComponent(WeaponHolderComponent()))
        start()
        val prepared = named("Explosion:prepare").map { it.requireComponent<ParticleEmitter>() }
        assertEquals(setOf(false to true, true to false), prepared.map { it.additive to it.lit }.toSet())
        assertTrue(prepared.all { it.startSize == 0f && it.endSize == 0f && it.runtime.pool.count == 1 })
        assertEquals(listOf(PREFAB), spawned)
        assertTrue(named("Custom").single().requireComponent<Transform>().translation.y < -1000f)

        frames(60)
        assertEquals(emptyList<GameObject>(), named("Explosion:prepare") + named("Custom"))
        assertEquals(1, spawned.size, "once per scene")
    }

    @Test
    fun PlayWithNothingThatExplodes_PreparesNothing() {
        start()
        assertEquals(emptyList<GameObject>(), named("Explosion:prepare"))
        assertEquals(emptyList<String>(), spawned)
    }

    private companion object {
        val LAYERS = listOf("smoke", "dust", "fireball", "sparks", "flash")
        const val PREFAB = "Assets/Prefabs/Blast.prefab"
        val ROCKET = WeaponDefinition(
            "rocket", kind = WeaponKind.PROJECTILE,
            projectile = ProjectileDefinition(splashRadius = 4f, blastPrefab = PREFAB),
        )
    }
}
