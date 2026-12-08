package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.events.DestructibleDamaged
import com.pafoid.skate.engine.events.DiedEvent
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.destruction.DAMAGE_TYPE_EXPLOSION
import com.pafoid.skate.engine.physics3d.destruction.DAMAGE_TYPE_IMPACT
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-29g (§5.3): destructibles with a `HealthComponent` take damage through `HealthSystem` and break on death. */
class DestructionHealthTest {
    private val events = EventSystem()
    private val scene = Scene()
    private val hits = mutableListOf<HitEvent>()
    private val damaged = mutableListOf<DestructibleDamaged>()
    private val deaths = mutableListOf<DiedEvent>()
    private val fractured = mutableListOf<Fractured>()
    private val dt = 1f / 60f
    private val wall = GameObject("Wall").also { scene.addChild(it) }
    private lateinit var system: DestructionSystem

    /** [healthFirst] decides which system subscribes to hits first (the engine's order is not guaranteed). */
    private fun start(healthFirst: Boolean = true) {
        events.subscribe<HitEvent> { hits += it }
        events.subscribe<DestructibleDamaged> { damaged += it }
        events.subscribe<DiedEvent> { deaths += it }
        events.subscribe<Fractured> { fractured += it }
        if (healthFirst) HealthSystem(events)
        system = DestructionSystem(events)
        if (!healthFirst) HealthSystem(events)
        system.init(scene)
        scene.start()
    }

    private fun door(health: Float = 100f, resist: Map<String, Float> = emptyMap()) = GameObject("Door").apply {
        addComponent(Transform(Vector3f(4f, 0f, 0f)))
        addComponent(DestructibleComponent(mode = DestructionMode.REMOVE, integrity = 30f, impactThreshold = 10f, impactDamagePerNs = 1f))
        addComponent(HealthComponent(max = health).also { it.resistances.putAll(resist) })
    }.also { scene.addChild(it) }

    @Test
    fun Impact_OnHealthProp_BecomesAHitFromTheOtherBody_AndLeavesIntegrityAlone() {
        start()
        val door = door()

        events.publish(Collision(door, wall, Vector3f(4f, 1f, 0f), Vector3f(1f, 0f, 0f), 50f))
        system.fixedUpdate(dt)

        val hit = hits.single()
        assertSame(wall, hit.attacker)
        assertEquals(DAMAGE_TYPE_IMPACT, hit.type)
        assertEquals(40f, hit.amount, 1e-4f)
        assertEquals(60f, door.getComponent<HealthComponent>()!!.current, 1e-4f)
        assertEquals(30f, door.getComponent<DestructibleComponent>()!!.integrity, "integrity is not used")
        val crack = damaged.single()
        assertEquals(40f, crack.amount, 1e-4f)
        assertEquals(60f, crack.remaining, 1e-4f)
        assertEquals(Vector3f(4f, 1f, 0f), crack.point)
        assertTrue(fractured.isEmpty())
    }

    @Test
    fun Death_BreaksThePropOnce_AtTheKillingHit() {
        start()
        val door = door(health = 50f)

        system.damage(door, 30f, Vector3f(4f, 0.5f, 0f), DAMAGE_TYPE_EXPLOSION)
        system.damage(door, 30f, Vector3f(4f, 1.5f, 0f), DAMAGE_TYPE_EXPLOSION)
        assertFalse(system.damage(door, 30f, Vector3f(), DAMAGE_TYPE_EXPLOSION), "a dead or queued prop takes no more damage")
        system.fixedUpdate(dt)

        assertEquals(1, deaths.size)
        val event = fractured.single()
        assertSame(door, event.target)
        assertEquals(Vector3f(4f, 1.5f, 0f), event.point)
        assertFalse(door in scene.children)
    }

    @Test
    fun Resistances_ApplyToImpactDamage() {
        start()
        val door = door(resist = mapOf(DAMAGE_TYPE_IMPACT to 0.5f))

        events.publish(Collision(door, wall, Vector3f(), Vector3f(), 90f))
        system.fixedUpdate(dt)

        assertEquals(60f, door.getComponent<HealthComponent>()!!.current, 1e-3f, "80 damage halved")
    }

    @Test
    fun WeaponHit_BreaksHealthPropOnDeath_WhicheverSystemHearsItFirst() {
        for (healthFirst in listOf(true, false)) {
            fractured.clear()
            val local = Scene()
            val door = GameObject("Door").apply {
                addComponent(Transform(Vector3f(4f, 0f, 0f)))
                addComponent(DestructibleComponent(mode = DestructionMode.REMOVE))
                addComponent(HealthComponent(max = 20f))
            }.also { local.addChild(it) }
            val bus = EventSystem()
            bus.subscribe<Fractured> { fractured += it }
            if (healthFirst) HealthSystem(bus)
            val destruction = DestructionSystem(bus)
            if (!healthFirst) HealthSystem(bus)
            destruction.init(local)
            local.start()

            bus.publish(HitEvent(wall, door, 25f, "fire", Vector3f(4f, 2f, 0f)))
            destruction.fixedUpdate(dt)

            assertEquals(1, fractured.size, "health first: $healthFirst")
            // The weapon's point when this system saw the hit before the death; else the prop's position
            val expected = if (healthFirst) Vector3f(4f, 0f, 0f) else Vector3f(4f, 2f, 0f)
            assertEquals(expected, fractured.single().point, "health first: $healthFirst")
        }
    }

    @Test
    fun WeaponHit_OnPropWithoutHealth_LowersIntegrity() {
        start()
        val crate = GameObject("Crate").apply {
            addComponent(Transform())
            addComponent(DestructibleComponent(mode = DestructionMode.REMOVE, integrity = 40f))
        }.also { scene.addChild(it) }

        events.publish(HitEvent(wall, crate, 25f, "physical", Vector3f(0f, 1f, 0f)))
        assertEquals(15f, crate.getComponent<DestructibleComponent>()!!.integrity, 1e-4f)
        events.publish(HitEvent(wall, crate, 25f, "physical", Vector3f(0f, 1f, 0f)))
        system.fixedUpdate(dt)

        assertEquals(1, fractured.size)
        assertEquals(2, damaged.size)
    }

    @Test
    fun BreakNow_OnHealthProp_KillsItOnceAndBreaksOnce() {
        start()
        val door = door()

        assertTrue(system.breakNow(door, Vector3f(4f, 1f, 0f)))
        system.fixedUpdate(dt)

        assertTrue(door.getComponent<HealthComponent>()!!.dead)
        assertEquals(1, deaths.size)
        assertEquals(1, fractured.size)
    }
}
