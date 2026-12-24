package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.DamagedEvent
import com.pafoid.skate.engine.events.DiedEvent
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.stats.StatModifier
import com.pafoid.skate.engine.gameplay.stats.StatOp
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HealthSystemTest {
    private val events = EventSystem()
    private val items = ItemDatabase().apply { register(ItemDef("fire.vest", stats = mapOf("resist.fire" to 0.5f))) }
    private val system = HealthSystem(events, items)
    private val damaged = mutableListOf<DamagedEvent>()
    private val died = mutableListOf<DiedEvent>()

    init {
        events.subscribe<DamagedEvent> { damaged += it }
        events.subscribe<DiedEvent> { died += it }
    }

    private fun dummy(max: Float = 100f) = GameObject("Dummy").addComponent(HealthComponent(max))

    @Test
    fun Health_AHitLowersHealthAndPublishesDamagedSynchronously() {
        val target = dummy()
        events.publish(HitEvent(null, target, 30f))
        assertEquals(70f, target.requireComponent<HealthComponent>().current)
        assertEquals(listOf(DamagedEvent(target, 30f, 70f)), damaged, "applied before publish returns")
        assertTrue(died.isEmpty())
    }

    @Test
    fun Health_DamagedTellsWhereItCameFrom_TheAttackerElseTheHitPoint() {
        val attacker = GameObject("Attacker").addComponent(Transform(Vector3f(4f, 0f, 2f)))
        val target = dummy().addComponent(Transform())
        events.publish(HitEvent(attacker, target, 1f, point = Vector3f(1f, 1f, 1f)))
        events.publish(HitEvent(null, target, 1f, point = Vector3f(0f, 0f, -3f)))
        events.publish(HitEvent(target, target, 1f))
        assertEquals(listOf(Vector3f(4f, 0f, 2f), Vector3f(0f, 0f, -3f), null), damaged.map { it.origin })
    }

    @Test
    fun Health_ReachingZeroPublishesDiedExactlyOnceAndDeadTargetsIgnoreHits() {
        val attacker = GameObject("Attacker")
        val target = dummy(max = 50f)
        events.publish(HitEvent(attacker, target, 30f))
        events.publish(HitEvent(attacker, target, 30f))
        events.publish(HitEvent(attacker, target, 30f))
        val health = target.requireComponent<HealthComponent>()
        assertEquals(0f, health.current)
        assertTrue(health.dead)
        assertEquals(listOf(DiedEvent(target, attacker)), died)
        assertEquals(listOf(30f, 20f), damaged.map { it.applied }, "the killing hit reports only what was left; later hits none")
    }

    @Test
    fun Health_EquipmentResistanceReducesItsDamageType() {
        val target = dummy().addComponent(EquipmentComponent(linkedMapOf("TORSO" to ItemStack("fire.vest", 1))))
        target.requireComponent<HealthComponent>().resistances["fire"] = 0.2f
        events.publish(HitEvent(null, target, 40f, "fire"))
        events.publish(HitEvent(null, target, 40f, "physical"))
        assertEquals(listOf(12f, 40f), damaged.map { it.applied })
    }

    @Test
    fun Health_ObjectsWithoutHealthAreNotDamaged() {
        events.publish(HitEvent(null, GameObject("Rock"), 10f))
        assertTrue(damaged.isEmpty())
    }

    @Test
    fun ComponentRegistry_HealthInstantiatesMapsBackAndRoundTrips() {
        assertTrue(ComponentRegistry.entry(HealthComponent::class)?.create?.invoke() is HealthComponent)
        assertTrue(ComponentRegistry.isRegistered(HealthComponent::class))
        val health = HealthComponent(80f, 35f).apply { resistances["fire"] = 0.25f }
        val serializer = Serializer()
        val copy = serializer.decode<Component>(serializer.encode<Component>(health)) as HealthComponent
        assertEquals(listOf(80f, 35f), listOf(copy.max, copy.current))
        assertEquals(mapOf("fire" to 0.25f), copy.resistances)
    }

    private fun running(target: GameObject) {
        val scene = Scene("health")
        scene.addChild(target)
        system.init(scene)
        scene.isRunning = true
    }

    @Test
    fun MaxHealth_ScalesTheMaximumAndKeepsTheFraction_ThereAndBack() {
        val stats = StatsComponent(mutableListOf("maxHealth=1"))
        val target = GameObject("Dummy").addComponent(HealthComponent(100f, 50f)).addComponent(stats)
        val health = target.requireComponent<HealthComponent>()
        running(target)
        val boost = stats.set.addModifier(StatModifier("maxHealth", StatOp.PERCENT_ADD, 0.5f))
        repeat(3) { system.update(0.016f) }
        assertEquals(listOf(150f, 75f), listOf(health.max, health.current))

        events.publish(HitEvent(null, target, 45f))
        stats.set.removeModifier(boost)
        system.update(0.016f)
        assertEquals(100f, health.max)
        assertEquals(20f, health.current, 1e-3f)
    }

    @Test
    fun MaxHealth_AMaximumSetWhileItIsBoosted_IsTheBoostedOne() {
        val stats = StatsComponent(mutableListOf("maxHealth=2"))
        val target = dummy().addComponent(stats)
        val health = target.requireComponent<HealthComponent>()
        running(target)
        system.update(0.016f)
        health.max = 300f
        system.update(0.016f)
        assertEquals(300f, health.max)
        stats.set.setBase("maxHealth", 1f)
        system.update(0.016f)
        assertEquals(150f, health.max, 1e-3f)
    }

    @Test
    fun MaxHealth_AtZero_LeavesALivingObjectSomeHealth() {
        val target = dummy().addComponent(StatsComponent(mutableListOf("maxHealth=0")))
        val health = target.requireComponent<HealthComponent>()
        running(target)
        system.update(0.016f)
        assertTrue(health.current > 0f)
        assertFalse(health.dead)
    }

    @Test
    fun MaxHealth_WithoutTheStatOrOutsidePlay_ChangesNothing() {
        val plain = dummy().addComponent(StatsComponent(mutableListOf("strength=3")))
        running(plain)
        system.update(0.016f)
        assertEquals(100f, plain.requireComponent<HealthComponent>().max)

        val edited = dummy().addComponent(StatsComponent(mutableListOf("maxHealth=2")))
        val scene = Scene("edit").also { it.addChild(edited) }
        system.init(scene)
        system.update(0.016f)
        assertEquals(100f, edited.requireComponent<HealthComponent>().max)
    }
}
