package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPickupComponent
import com.pafoid.skate.engine.events.ItemAdded
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.weapons.AmmoChanged
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponPickedUp
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import kotlin.reflect.KClass

/** Gives [WeaponPickupComponent]s to the first [WeaponHolderComponent] within reach. */
class WeaponPickupSystem(
    private val events: EventSystem,
    private val weapons: WeaponLibrary,
    private val items: ItemDatabase,
) : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(WeaponSystem::class)

    private val pickups = query(WeaponPickupComponent::class, Transform::class, includeDisabled = true)
    private val holders = query(WeaponHolderComponent::class, Transform::class)

    @Suppress("LoopWithTooManyJumpStatements") // skips dead and unconfigured pickups
    override fun update(dt: Float) {
        if (scene.isPaused) return
        val all = ArrayList<GameObject>()
        pickups.forEach { all += it }
        for (go in all) {
            val pickup = go.getComponent<WeaponPickupComponent>() ?: continue
            if (go.isDead) continue
            if (!go.isEnabled) {
                respawn(go, pickup, dt)
            } else if (pickup.enabled) {
                holderNear(go, pickup)?.let { take(go, pickup, it) }
            }
        }
    }

    private fun respawn(go: GameObject, pickup: WeaponPickupComponent, dt: Float) {
        if (pickup.respawnLeft <= 0f) return
        pickup.respawnLeft -= dt
        if (pickup.respawnLeft > 0f) return
        pickup.respawnLeft = 0f
        pickup.ammoLeft = -1
        go.isEnabled = true
    }

    private fun holderNear(go: GameObject, pickup: WeaponPickupComponent): GameObject? {
        val at = go.requireComponent<Transform>().worldMatrix.getTranslation(Vector3f())
        var found: GameObject? = null
        holders.forEach { holder ->
            if (found != null || holder === go || isCorpse(holder)) return@forEach
            val position = holder.requireComponent<Transform>().worldMatrix.getTranslation(Vector3f())
            if (position.distance(at) <= pickup.radius) found = holder
        }
        return found
    }

    @Suppress("ReturnCount") // guard clauses keep the flow flat
    private fun take(go: GameObject, pickup: WeaponPickupComponent, holderObject: GameObject) {
        val holder = holderObject.getComponent<WeaponHolderComponent>() ?: return
        val weapon = pickup.weaponId.takeIf { weapons[it] != null }
        val newWeapon = weapon != null && weapon !in holder.weapons
        val ammoItem = pickup.ammoItem.ifBlank { weapon?.let { weapons[it]?.ammoType }.orEmpty() }
        val spare = if (newWeapon) 0 else pickup.loadedRounds.coerceAtLeast(0)
        val offered = (if (pickup.ammoLeft >= 0) pickup.ammoLeft else pickup.ammoCount) + spare
        val given = give(holderObject, ammoItem, offered)
        if (!newWeapon && given == 0) return
        if (newWeapon) {
            holder.weapons += weapon
            if (pickup.loadedRounds >= 0) holder.magazines[weapon] = pickup.loadedRounds
        }
        if (pickup.loadedRounds >= 0) pickup.loadedRounds = 0
        events.publish(WeaponPickedUp(holderObject, weapon.orEmpty(), ammoItem, given))
        if (given > 0) publishAmmo(holderObject, holder, ammoItem)
        pickup.ammoLeft = offered - given
        if (pickup.ammoLeft > 0) return
        if (pickup.respawnSeconds > 0f) {
            pickup.respawnLeft = pickup.respawnSeconds
            go.isEnabled = false
        } else {
            go.destroy()
        }
    }

    @Suppress("ReturnCount") // guard clauses keep the flow flat
    private fun give(holderObject: GameObject, ammoItem: String, count: Int): Int {
        if (count <= 0 || ammoItem.isBlank()) return 0
        val def = items[ammoItem] ?: return 0
        val inventory = holderObject.getComponent<InventoryComponent>()?.inventory ?: return 0
        val given = count - inventory.add(def, count)
        if (given > 0) events.publish(ItemAdded(holderObject, ammoItem, given))
        return given
    }

    private fun publishAmmo(holderObject: GameObject, holder: WeaponHolderComponent, ammoItem: String) {
        val inventory = holderObject.getComponent<InventoryComponent>()?.inventory ?: return
        val reserve = inventory.count(ammoItem)
        for (id in holder.weapons) {
            val def = weapons[id] ?: continue
            if (def.ammoType == ammoItem) {
                val loaded = holder.states[id]?.magazine ?: holder.magazines[id] ?: def.magazineSize
                events.publish(AmmoChanged(holderObject, id, loaded, reserve))
            }
        }
    }
}
