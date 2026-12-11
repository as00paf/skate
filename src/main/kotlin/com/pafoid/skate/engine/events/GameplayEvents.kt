package com.pafoid.skate.engine.events

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.gameplay.items.ItemStack
import org.joml.Vector3f
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.combat.DamageTypes
import com.pafoid.skate.engine.physics3d.ALL_LAYERS

/** Gameplay events (GPL-24): requests ask a system for a change, results report what happened. */
open class GameplayEvent(eventName: String) : Event(eventName)

/** Changes to an `InventoryComponent` / `EquipmentComponent`, applied by `InventorySystem` (GPL-24 §3.3). */
sealed class InventoryRequest(eventName: String) : GameplayEvent(eventName) {
    abstract val owner: GameObject

    data class Add(override val owner: GameObject, val itemId: String, val count: Int = 1) :
        InventoryRequest("inventory.request.add")

    data class Remove(override val owner: GameObject, val slot: Int, val count: Int = 1) :
        InventoryRequest("inventory.request.remove")

    data class Move(override val owner: GameObject, val from: Int, val to: Int) :
        InventoryRequest("inventory.request.move")

    /** Equips the item in inventory [slot] into its `EquipDef.slot`; the item worn there goes back to [slot]. */
    data class Equip(override val owner: GameObject, val slot: Int) : InventoryRequest("inventory.request.equip")

    /** Puts the item worn in [slotId] back into the inventory. */
    data class Unequip(override val owner: GameObject, val slotId: String) : InventoryRequest("inventory.request.unequip")

    /**
     * Moves up to [count] of [owner]'s inventory [slot] into [to]'s inventory (GPL-64: taking from or putting into an
     * open container). What does not fit stays in [slot] and is reported as `InventoryFull` for [to].
     */
    data class Transfer(override val owner: GameObject, val slot: Int, val to: GameObject, val count: Int = Int.MAX_VALUE) :
        InventoryRequest("inventory.request.transfer")
}

/**
 * [opener] used a container (an interactable with the `open` action and an inventory, GPL-64): the game shows both
 * inventories and moves items with [InventoryRequest.Transfer].
 */
data class ContainerOpened(val opener: GameObject, val container: GameObject) : GameplayEvent("interaction.container_opened")

/** [count] of [itemId] went into [owner]'s inventory. */
data class ItemAdded(val owner: GameObject, val itemId: String, val count: Int) : GameplayEvent("inventory.added")

/** [stack] left [owner]'s inventory (removed, or broken when [broken]). */
data class ItemRemoved(val owner: GameObject, val stack: ItemStack, val broken: Boolean = false) :
    GameplayEvent("inventory.removed")

data class ItemEquipped(val owner: GameObject, val slotId: String, val stack: ItemStack) : GameplayEvent("inventory.equipped")

data class ItemUnequipped(val owner: GameObject, val slotId: String, val stack: ItemStack) :
    GameplayEvent("inventory.unequipped")

/** [overflow] of [itemId] did not fit in [owner]'s inventory. */
data class InventoryFull(val owner: GameObject, val itemId: String, val overflow: Int) : GameplayEvent("inventory.full")

/** A request was refused; [reason] is a stable code (`unknown_item`, `not_equippable`, `no_slot`, …). */
data class InventoryRefused(val request: InventoryRequest, val reason: String) : GameplayEvent("inventory.refused")

/** [attacker] (null for the world: falls, hazards) hits [target] for [amount] of [type] damage (GPL-24 §4.2). */
data class HitEvent(
    val attacker: GameObject?,
    val target: GameObject,
    val amount: Float,
    val type: String = "physical",
    val point: Vector3f = Vector3f(),
    val normal: Vector3f = Vector3f(),
) : GameplayEvent("gameplay.hit")

/**
 * A request to attack (GPL-28, GPL-24 §4.3), from an `AttackComponent`, a script or game code; `CombatSystem` resolves
 * it with scene queries on its next update and publishes a [HitEvent] per target, then [AttackResolved]. The attack
 * starts at [origin] and goes along [direction] (normalized by the system) for [range] m; a melee swing is a capsule
 * of [radius], an area attack a sphere of [radius] around [origin].
 */
data class AttackRequest(
    val attacker: GameObject?,
    val kind: AttackKind,
    val origin: Vector3f,
    val direction: Vector3f,
    val damage: Float,
    val type: String = DamageTypes.PHYSICAL,
    val range: Float = 1.5f,
    val radius: Float = 0.4f,
    val layerMask: Int = ALL_LAYERS,
) : GameplayEvent("combat.attack")

/** [request] was resolved: [targets] took a hit (empty: a miss, or a shot blocked by something that takes no damage). */
data class AttackResolved(val request: AttackRequest, val targets: List<GameObject>) : GameplayEvent("combat.resolved")

/** [applied] damage got through to [target], which has [remaining] health left. */
data class DamagedEvent(val target: GameObject, val applied: Float, val remaining: Float) : GameplayEvent("gameplay.damaged")

/** [target]'s health reached 0; published once. */
data class DiedEvent(val target: GameObject, val killer: GameObject?) : GameplayEvent("gameplay.died")

/** [interactor]'s focus moved to [target] (null: nothing in reach); the HUD shows [promptKey] (GPL-24 §5.2). */
data class InteractionFocusChanged(val interactor: GameObject, val target: GameObject?, val promptKey: String?) :
    GameplayEvent("interaction.focus")

/** [interactor] used [target]; game code and scripts handle their own [actionId]s. */
data class InteractEvent(val interactor: GameObject, val target: GameObject, val actionId: String) :
    GameplayEvent("interaction.interact")

/** A trick landed: [trickName] is its game string key. */
data class TrickCompleted(val trickName: String, val score: Int, val style: Float) : GameplayEvent("trick.completed")

/**
 * [rider]'s [mount] was recalled into its hand (GPL-29 §6B): it was at [from] and is now at [to] (world positions).
 * Published by `MountSystem`.
 */
data class MountRecalled(val rider: GameObject, val mount: GameObject, val from: Vector3f, val to: Vector3f) :
    GameplayEvent("mount.recalled")

/**
 * [body]'s breath underwater changed (GPL-29 §6A): [fraction] left (0..1), [warning] below its swim component's
 * warning share. Published by `SwimSystem` on 1 % steps, across the warning, and on reaching empty or full.
 */
data class BreathChanged(val body: GameObject, val fraction: Float, val warning: Boolean) : GameplayEvent("swim.breath")

/** [body] came up to the surface from under water (GPL-69): it surfaces, or a dive-in ends with the head out. */
data class SwimSurfaced(val body: GameObject) : GameplayEvent("swim.surfaced")

/** [body] went under (GPL-69): a dive from the surface, or a running jump that dives into deep water ([diveIn]). */
data class SwimDived(val body: GameObject, val diveIn: Boolean = false) : GameplayEvent("swim.dived")

/**
 * A noise AIs may hear: heard within [loudness] metres of [position], scaled by each listener's hearing.
 * The engine makes one per attack and per running step or landing; games and scripts may publish their own.
 */
data class NoiseEvent(val position: Vector3f, val loudness: Float, val source: GameObject?) : GameplayEvent("ai.noise")

/** [ai]'s brain went from [from] to [to]. */
data class AiStateChanged(val ai: GameObject, val from: AiState, val to: AiState) : GameplayEvent("ai.state_changed")

/** [ai] noticed [target]: it saw it, felt a hit from it, or an ally reported it. */
data class AiTargetSpotted(val ai: GameObject, val target: GameObject) : GameplayEvent("ai.target_spotted")
