package com.pafoid.skate.engine.events

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.CharacterPosture
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.combat.DamageTypes
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.gameplay.traversal.MoveRefusalReason
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import org.joml.Vector3f

open class GameplayEvent(eventName: String) : Event(eventName)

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

    data class Unequip(override val owner: GameObject, val slotId: String) : InventoryRequest("inventory.request.unequip")

    /** What does not fit stays in [slot] and is reported as `InventoryFull` for [to]. */
    data class Transfer(override val owner: GameObject, val slot: Int, val to: GameObject, val count: Int = Int.MAX_VALUE) :
        InventoryRequest("inventory.request.transfer")
}

data class ContainerOpened(val opener: GameObject, val container: GameObject) : GameplayEvent("interaction.container_opened")

data class ItemAdded(val owner: GameObject, val itemId: String, val count: Int) : GameplayEvent("inventory.added")

data class ItemRemoved(val owner: GameObject, val stack: ItemStack, val broken: Boolean = false) :
    GameplayEvent("inventory.removed")

data class ItemEquipped(val owner: GameObject, val slotId: String, val stack: ItemStack) : GameplayEvent("inventory.equipped")

data class ItemUnequipped(val owner: GameObject, val slotId: String, val stack: ItemStack) :
    GameplayEvent("inventory.unequipped")

data class InventoryFull(val owner: GameObject, val itemId: String, val overflow: Int) : GameplayEvent("inventory.full")

/** A request was refused; [reason] is a stable code (`unknown_item`, `not_equippable`, `no_slot`, …). */
data class InventoryRefused(val request: InventoryRequest, val reason: String) : GameplayEvent("inventory.refused")

/** [attacker] is null for the world (falls, hazards), and [attack] for a hit no [AttackRequest] dealt. */
data class HitEvent(
    val attacker: GameObject?,
    val target: GameObject,
    val amount: Float,
    val type: String = "physical",
    val point: Vector3f = Vector3f(),
    val normal: Vector3f = Vector3f(),
    val attack: AttackRequest? = null,
) : GameplayEvent("gameplay.hit")

/**
 * An explosion, published before the hits it deals. [source] is what went off (a shell's shooter, the prop that broke)
 * and [attacker] who set it off; both are null for one a script or the world caused. [normal] and [surface] are those
 * of what it went off against: straight up and blank in the air. [prefab] is what a weapon shows in place of the
 * built-in explosion; blank for that one.
 */
data class Exploded(
    val source: GameObject?,
    val attacker: GameObject?,
    val point: Vector3f,
    val normal: Vector3f,
    val surface: String,
    val radius: Float,
    val prefab: String = "",
    /** The weapon whose shell went off; blank for any other blast. */
    val weaponId: String = "",
) : GameplayEvent("gameplay.exploded")

/**
 * `CombatSystem` resolves it with scene queries on its next update and publishes a [HitEvent] per target, then
 * [AttackResolved]. [direction] is normalized by the system; a melee swing is a capsule of [radius], an area attack a
 * sphere of [radius] around [origin].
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
    /** As `AttackComponent.attackClip` and `hitClip`. */
    val attackClip: String = "",
    val hitClip: String = "",
) : GameplayEvent("combat.attack")

/** [request] was resolved: [targets] took a hit (empty: a miss, or a shot blocked by something that takes no damage). */
data class AttackResolved(val request: AttackRequest, val targets: List<GameObject>) : GameplayEvent("combat.resolved")

/** [origin] is where the damage came from in the world: the attacker, else the hit point; null when unknown. */
data class DamagedEvent(
    val target: GameObject,
    val applied: Float,
    val remaining: Float,
    val origin: Vector3f? = null,
) : GameplayEvent("gameplay.damaged")

/** [target]'s health reached 0; published once. */
data class DiedEvent(val target: GameObject, val killer: GameObject?) : GameplayEvent("gameplay.died")

data class InteractionFocusChanged(val interactor: GameObject, val target: GameObject?, val promptKey: String?) :
    GameplayEvent("interaction.focus")

data class InteractEvent(val interactor: GameObject, val target: GameObject, val actionId: String) :
    GameplayEvent("interaction.interact")

data class TrickCompleted(val trickName: String, val score: Int, val style: Float) : GameplayEvent("trick.completed")

/** [from] and [to] are world positions. */
data class MountRecalled(val rider: GameObject, val mount: GameObject, val from: Vector3f, val to: Vector3f) :
    GameplayEvent("mount.recalled")

/** Published by `SwimSystem` on 1 % steps, across the warning, and on reaching empty or full. */
data class BreathChanged(val body: GameObject, val fraction: Float, val warning: Boolean) : GameplayEvent("swim.breath")

/** It surfaces, or a dive-in ends with the head out. */
data class SwimSurfaced(val body: GameObject) : GameplayEvent("swim.surfaced")

/** A dive from the surface, or a running jump that dives into deep water ([diveIn]). */
data class SwimDived(val body: GameObject, val diveIn: Boolean = false) : GameplayEvent("swim.dived")

/** The traversal move [character] is in changed; NONE is back to walking, falling or swimming. */
data class CharacterTraversalChanged(val character: GameObject, val from: TraversalState, val to: TraversalState) :
    GameplayEvent("character.traversal")

data class CharacterPostureChanged(val character: GameObject, val from: CharacterPosture, val to: CharacterPosture) :
    GameplayEvent("character.posture")

data class CharacterSwimChanged(val character: GameObject, val from: SwimState, val to: SwimState) :
    GameplayEvent("character.swim")

/** [character] touched the ground or left it. */
data class CharacterGroundedChanged(val character: GameObject, val grounded: Boolean) :
    GameplayEvent("character.grounded")

/** [character] wanted [move] and could not: once per jump press, and once for a move that is tried every frame. */
data class CharacterMoveRefused(val character: GameObject, val move: TraversalState, val reason: MoveRefusalReason) :
    GameplayEvent("character.move_refused")

/**
 * A noise AIs may hear: heard within [loudness] metres of [position], scaled by each listener's hearing.
 * The engine makes one per attack and per running step or landing; games and scripts may publish their own.
 */
data class NoiseEvent(val position: Vector3f, val loudness: Float, val source: GameObject?) : GameplayEvent("ai.noise")

data class AiStateChanged(val ai: GameObject, val from: AiState, val to: AiState) : GameplayEvent("ai.state_changed")

data class AiTargetSpotted(val ai: GameObject, val target: GameObject) : GameplayEvent("ai.target_spotted")
