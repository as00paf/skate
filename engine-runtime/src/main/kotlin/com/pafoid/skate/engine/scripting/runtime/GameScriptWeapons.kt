package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.events.GameplayEvent
import com.pafoid.skate.engine.events.ItemAdded
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.weapons.Ammo
import com.pafoid.skate.engine.gameplay.weapons.AmmoChanged
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponPickedUp
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptWeaponAmmo
import com.pafoid.skate.engine.scripting.api.ScriptWeapons

/** [ScriptWeapons] over the WeaponHolder component of [owner]; [on] registers an event handler owned by the script. */
@Suppress("TooManyFunctions") // one member per ScriptWeapons call
class GameScriptWeapons(
    private val owner: GameObject,
    private val library: WeaponLibrary,
    private val items: ItemDatabase?,
    private val publish: (GameplayEvent) -> Unit,
    private val on: (String, (Any?) -> Unit) -> Unit,
    private val warn: (String) -> Unit,
) : ScriptWeapons {
    private val holder: WeaponHolderComponent?
        get() = owner.getComponent<WeaponHolderComponent>()
            ?: run {
                warn("'${owner.name}' has no WeaponHolder component")
                null
            }

    override val active: String get() = holder?.activeId.orEmpty()

    override val owned: List<String> get() = holder?.weapons?.toList().orEmpty()

    override fun has(weapon: String) = holder?.let { weapon in it.weapons } ?: false

    @Suppress("ReturnCount") // guard clauses keep the flow flat
    override fun give(weapon: String, ammo: Int): Boolean {
        val holder = holder ?: return false
        val def = library[weapon] ?: return false.also { warn("Unknown weapon '$weapon'") }
        val isNew = weapon !in holder.weapons
        if (isNew) holder.weapons += weapon
        val given = giveAmmo(def.ammoType, ammo)
        if (!isNew && given == 0) return false
        publish(WeaponPickedUp(owner, weapon, def.ammoType, given))
        if (given > 0) publishAmmo(holder, def.ammoType)
        return true
    }

    private fun giveAmmo(ammoType: String, count: Int): Int {
        val def = if (count > 0 && ammoType.isNotBlank()) items?.get(ammoType) else null
        val inventory = owner.getComponent<InventoryComponent>()?.inventory
        val given = if (def != null && inventory != null) count - inventory.add(def, count) else 0
        if (given > 0) publish(ItemAdded(owner, ammoType, given))
        return given
    }

    private fun publishAmmo(holder: WeaponHolderComponent, ammoType: String) {
        for (id in holder.weapons) {
            if (library[id]?.ammoType == ammoType) {
                val ammo = ammoOf(holder, id)
                publish(AmmoChanged(owner, id, ammo.magazine, ammo.reserve))
            }
        }
    }

    override fun fire(hold: Boolean) {
        holder?.requestFire(hold)
    }

    override fun releaseFire() {
        holder?.releaseFire()
    }

    override fun reload() {
        holder?.requestReload()
    }

    override fun detonate() {
        holder?.requestDetonate()
    }

    override fun switchTo(weapon: String): Boolean {
        val holder = holder
        val index = holder?.weapons?.indexOf(weapon) ?: -1
        if (index >= 0) holder?.requestSwitch(index)
        return index >= 0
    }

    override fun ammo(weapon: String): ScriptWeaponAmmo {
        val holder = holder ?: return ScriptWeaponAmmo(0, 0)
        return ammoOf(holder, weapon.ifEmpty { holder.activeId.orEmpty() })
    }

    private fun ammoOf(holder: WeaponHolderComponent, id: String): ScriptWeaponAmmo {
        val def = library[id] ?: return ScriptWeaponAmmo(0, 0)
        val magazine = holder.states[id]?.magazine ?: holder.magazines[id] ?: def.magazineSize
        val inventory = owner.getComponent<InventoryComponent>()?.inventory
        val reserve = if (def.ammoType.isBlank()) -1 else Ammo.reserve(inventory, def.ammoType)
        return ScriptWeaponAmmo(magazine, reserve)
    }

    override fun onFired(handler: (weapon: String) -> Unit) =
        on("weapon.fired") { payload -> mine(payload)?.let { handler(it["weaponId"].toString()) } }

    override fun onHit(handler: (weapon: String, target: ScriptEntity, damage: Float) -> Unit) =
        on("weapon.hit") { payload ->
            mine(payload)?.let {
                val target = it["target"] as? ScriptEntity ?: return@let
                handler(it["weaponId"].toString(), target, (it["damage"] as Number).toFloat())
            }
        }

    private fun mine(payload: Any?): Map<*, *>? =
        (payload as? Map<*, *>)?.takeIf { (it["holder"] as? ScriptEntity)?.id == owner.uId }
}
