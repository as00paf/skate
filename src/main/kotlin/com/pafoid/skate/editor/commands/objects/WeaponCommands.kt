package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.gameplay.items.ItemStack

class GiveWeaponCommand(private val holder: WeaponHolderComponent, private val weaponId: String) : Command {
    private var index = -1

    val isNoOp: Boolean get() = weaponId in holder.weapons

    override fun execute() {
        index = holder.weapons.size
        holder.weapons += weaponId
    }

    override fun undo() {
        holder.weapons.remove(weaponId)
        holder.states.remove(weaponId)
        if (holder.active >= holder.weapons.size) holder.active = (holder.weapons.size - 1).coerceAtLeast(0)
    }

    override fun getDisplayName(): String = javaClass.simpleName

    override fun getTargetName(): String = weaponId
}

class SetWeaponAmmoCommand(
    private val holder: WeaponHolderComponent,
    private val inventory: InventoryComponent?,
    private val weaponId: String,
    private val magazine: Int?,
    private val slotsAfter: List<ItemStack?>?,
) : Command {
    private val magazineBefore = holder.magazines[weaponId]
    private val stateMagazineBefore = holder.states[weaponId]?.magazine
    private val slotsBefore = inventory?.slots?.map { it?.copy() }

    val isNoOp: Boolean
        get() {
            val magazineSame = magazine == null || (stateMagazineBefore ?: magazineBefore) == magazine
            return magazineSame && (slotsAfter == null || slotsAfter == slotsBefore)
        }

    override fun execute() {
        if (magazine != null) {
            holder.magazines[weaponId] = magazine
            holder.states[weaponId]?.setMagazine(magazine)
        }
        if (slotsAfter != null) replaceSlots(slotsAfter)
    }

    override fun undo() {
        if (magazine != null) {
            if (magazineBefore != null) {
                holder.magazines[weaponId] = magazineBefore
            } else {
                holder.magazines.remove(weaponId)
            }
            stateMagazineBefore?.let { holder.states[weaponId]?.setMagazine(it) }
        }
        if (slotsAfter != null && slotsBefore != null) replaceSlots(slotsBefore)
    }

    private fun replaceSlots(slots: List<ItemStack?>) {
        inventory?.slots?.run {
            clear()
            addAll(slots.map { it?.copy() })
        }
    }

    override fun getDisplayName(): String = javaClass.simpleName

    override fun getTargetName(): String = weaponId
}
