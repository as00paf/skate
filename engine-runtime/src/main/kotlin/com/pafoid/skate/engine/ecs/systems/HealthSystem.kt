package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.DamagedEvent
import com.pafoid.skate.engine.events.DiedEvent
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.combat.DamageMath
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.stats.BuiltInStats
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Damage is applied synchronously in the subscriber: `EventSystem.publish` is synchronous, so the order of hits is the
 * order they were published. Hits on a dead target are ignored.
 * While the scene runs, the [BuiltInStats.MAX_HEALTH] stat multiplies [HealthComponent.max].
 */
class HealthSystem(private val events: EventSystem, private val items: ItemDatabase = ItemDatabase()) : System() {
    override val runsInEditMode: Boolean get() = true

    override val runsAfter: List<KClass<out System>> get() = listOf(StatsSystem::class)

    private val withHealth = query(HealthComponent::class)

    init {
        events.subscribe<HitEvent> { apply(it) }
    }

    override fun update(dt: Float) {
        if (!scene.isRunning || scene.isPaused) return
        withHealth.forEach { go ->
            go.getComponent<HealthComponent>()?.scaleMax(BuiltInStats.factor(go, BuiltInStats.MAX_HEALTH))
        }
    }

    private fun apply(hit: HitEvent) {
        val health = hit.target.getComponent<HealthComponent>() ?: return
        if (health.dead) return
        val worn = hit.target.getComponent<EquipmentComponent>()?.equipped?.values.orEmpty()
        val amount = DamageMath.resolve(hit.amount, hit.type, health.resistances, DamageMath.equipmentStats(worn, items))
        val applied = minOf(amount, health.current.coerceAtLeast(0f))
        health.current = (health.current - amount).coerceAtLeast(0f)
        events.publish(DamagedEvent(hit.target, applied, health.current, originOf(hit)))
        if (health.current <= 0f) {
            health.dead = true
            events.publish(DiedEvent(hit.target, hit.attacker))
        }
    }

    private fun originOf(hit: HitEvent): Vector3f? {
        val attacker = hit.attacker?.takeIf { it !== hit.target && it.getComponent<Transform>() != null }
        return attacker?.let(CharacterBodies::positionOf) ?: Vector3f(hit.point).takeIf { it.lengthSquared() > 0f }
    }
}
