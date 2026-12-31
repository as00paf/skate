package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.events.AiStateChanged
import com.pafoid.skate.engine.events.AiTargetSpotted
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.events.AttackResolved
import com.pafoid.skate.engine.events.BreathChanged
import com.pafoid.skate.engine.events.CharacterGroundedChanged
import com.pafoid.skate.engine.events.CharacterMoveRefused
import com.pafoid.skate.engine.events.CharacterPostureChanged
import com.pafoid.skate.engine.events.CharacterSwimChanged
import com.pafoid.skate.engine.events.CharacterTraversalChanged
import com.pafoid.skate.engine.events.ContainerOpened
import com.pafoid.skate.engine.events.DamagedEvent
import com.pafoid.skate.engine.events.DiedEvent
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.events.GameplayEvent
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.events.InteractEvent
import com.pafoid.skate.engine.events.InteractionFocusChanged
import com.pafoid.skate.engine.events.InventoryFull
import com.pafoid.skate.engine.events.InventoryRefused
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.events.ItemAdded
import com.pafoid.skate.engine.events.ItemEquipped
import com.pafoid.skate.engine.events.ItemRemoved
import com.pafoid.skate.engine.events.ItemUnequipped
import com.pafoid.skate.engine.events.MountRecalled
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.events.SwimDived
import com.pafoid.skate.engine.events.SwimSurfaced
import com.pafoid.skate.engine.events.TrickCompleted
import com.pafoid.skate.engine.gameplay.achievements.AchievementProgressed
import com.pafoid.skate.engine.gameplay.achievements.AchievementUnlocked
import com.pafoid.skate.engine.gameplay.currency.CurrencyChanged
import com.pafoid.skate.engine.gameplay.currency.CurrencySpendFailed
import com.pafoid.skate.engine.gameplay.currency.ShopPurchased
import com.pafoid.skate.engine.gameplay.currency.ShopSold
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.quests.QuestCompleted
import com.pafoid.skate.engine.gameplay.quests.QuestFailed
import com.pafoid.skate.engine.gameplay.quests.QuestObjectiveCompleted
import com.pafoid.skate.engine.gameplay.quests.QuestObjectiveProgressed
import com.pafoid.skate.engine.gameplay.quests.QuestStarted
import com.pafoid.skate.engine.gameplay.stats.StatChanged
import com.pafoid.skate.engine.gameplay.weapons.AmmoChanged
import com.pafoid.skate.engine.gameplay.weapons.FlashWentOff
import com.pafoid.skate.engine.gameplay.weapons.WeaponDryFire
import com.pafoid.skate.engine.gameplay.weapons.WeaponFired
import com.pafoid.skate.engine.gameplay.weapons.WeaponHit
import com.pafoid.skate.engine.gameplay.weapons.WeaponImpact
import com.pafoid.skate.engine.gameplay.weapons.WeaponPickedUp
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadFinished
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadStarted
import com.pafoid.skate.engine.gameplay.weapons.WeaponSwitched
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.ui.PauseRequested
import org.joml.Vector3f
import kotlin.reflect.KClass

/** How one [GameplayEvent] type reaches scripts: its payload, built from script types only. */
internal class GameplayEventBinding<E : GameplayEvent>(
    val type: KClass<E>,
    private val payload: (E, ScriptFacadeEnv) -> Any,
) {
    @Suppress("UNCHECKED_CAST")
    fun payloadOf(event: GameplayEvent, env: ScriptFacadeEnv): Any = payload(event as E, env)
}

/**
 * Every [GameplayEvent] scripts receive through `ctx.events.on(event.eventName)`. Payloads hold script
 * types only: a `GameObject` becomes a [ScriptEntity], an [ItemStack] a map `{itemId, count}`, a vector a copy, an
 * enum its name, a nested request its own payload. Payloads are read-only maps with stable keys, except the AI events,
 * which keep their typed facades (`ScriptAiStateChange`, `ScriptAiTargetSpotted`).
 *
 * A new `GameplayEvent` subclass needs a row here; `GameplayEventBindingsTest` fails until it has one.
 */
object GameplayEventBindings {

    private fun <E : GameplayEvent> bind(type: KClass<E>, payload: (E, ScriptFacadeEnv) -> Any) =
        GameplayEventBinding(type, payload)

    private fun ScriptFacadeEnv.entity(go: GameObject): ScriptEntity = ScriptEntityImpl(go, this)
    private fun ScriptFacadeEnv.entityOrNull(go: GameObject?): ScriptEntity? = go?.let { entity(it) }
    private fun stack(stack: ItemStack): Map<String, Any> = mapOf("itemId" to stack.itemId, "count" to stack.count)
    private fun copy(v: Vector3f) = Vector3f(v)

    private fun request(request: InventoryRequest, env: ScriptFacadeEnv): Map<String, Any?> = when (request) {
        is InventoryRequest.Add -> mapOf("owner" to env.entity(request.owner), "itemId" to request.itemId, "count" to request.count)
        is InventoryRequest.Remove -> mapOf("owner" to env.entity(request.owner), "slot" to request.slot, "count" to request.count)
        is InventoryRequest.Move -> mapOf("owner" to env.entity(request.owner), "from" to request.from, "to" to request.to)
        is InventoryRequest.Equip -> mapOf("owner" to env.entity(request.owner), "slot" to request.slot)
        is InventoryRequest.Unequip -> mapOf("owner" to env.entity(request.owner), "slotId" to request.slotId)
        is InventoryRequest.Transfer -> mapOf(
            "owner" to env.entity(request.owner), "slot" to request.slot, "to" to env.entity(request.to), "count" to request.count,
        )
    }

    private fun attack(a: AttackRequest, env: ScriptFacadeEnv): Map<String, Any?> = mapOf(
        "attacker" to env.entityOrNull(a.attacker), "kind" to a.kind.name, "origin" to copy(a.origin),
        "direction" to copy(a.direction), "damage" to a.damage, "type" to a.type, "range" to a.range,
        "radius" to a.radius, "layerMask" to a.layerMask,
    )

    private fun change(character: GameObject, from: Enum<*>, to: Enum<*>, env: ScriptFacadeEnv): Map<String, Any> =
        mapOf("character" to env.entity(character), "from" to from.name, "to" to to.name)

    /** A request's payload, with its own event name under `event`. */
    private fun inventoryRequest(r: InventoryRequest, env: ScriptFacadeEnv): Map<String, Any?> =
        mapOf("event" to r.eventName) + request(r, env)

    private val all: List<GameplayEventBinding<*>> = listOf(
        bind(InventoryRequest.Add::class) { e, env -> request(e, env) },
        bind(InventoryRequest.Remove::class) { e, env -> request(e, env) },
        bind(InventoryRequest.Move::class) { e, env -> request(e, env) },
        bind(InventoryRequest.Equip::class) { e, env -> request(e, env) },
        bind(InventoryRequest.Unequip::class) { e, env -> request(e, env) },
        bind(InventoryRequest.Transfer::class) { e, env -> request(e, env) },
        bind(ItemAdded::class) { e, env -> mapOf("owner" to env.entity(e.owner), "itemId" to e.itemId, "count" to e.count) },
        bind(ItemRemoved::class) { e, env -> mapOf("owner" to env.entity(e.owner), "stack" to stack(e.stack), "broken" to e.broken) },
        bind(ItemEquipped::class) { e, env -> mapOf("owner" to env.entity(e.owner), "slotId" to e.slotId, "stack" to stack(e.stack)) },
        bind(ItemUnequipped::class) { e, env -> mapOf("owner" to env.entity(e.owner), "slotId" to e.slotId, "stack" to stack(e.stack)) },
        bind(InventoryFull::class) { e, env -> mapOf("owner" to env.entity(e.owner), "itemId" to e.itemId, "overflow" to e.overflow) },
        bind(InventoryRefused::class) { e, env -> mapOf("request" to inventoryRequest(e.request, env), "reason" to e.reason) },
        bind(HitEvent::class) { e, env ->
            mapOf(
                "attacker" to env.entityOrNull(e.attacker), "target" to env.entity(e.target), "amount" to e.amount,
                "type" to e.type, "point" to copy(e.point), "normal" to copy(e.normal),
            )
        },
        bind(AttackRequest::class) { e, env -> attack(e, env) },
        bind(AttackResolved::class) { e, env ->
            mapOf("request" to attack(e.request, env), "targets" to e.targets.map { env.entity(it) })
        },
        bind(DamagedEvent::class) { e, env ->
            mapOf(
                "target" to env.entity(e.target), "applied" to e.applied, "remaining" to e.remaining,
                "origin" to e.origin?.let(::copy),
            )
        },
        bind(DiedEvent::class) { e, env -> mapOf("target" to env.entity(e.target), "killer" to env.entityOrNull(e.killer)) },
        bind(WeaponFired::class) { e, env ->
            mapOf(
                "holder" to env.entity(e.holder), "weaponId" to e.weaponId,
                "origin" to copy(e.origin), "direction" to copy(e.direction),
            )
        },
        bind(WeaponDryFire::class) { e, env -> mapOf("holder" to env.entity(e.holder), "weaponId" to e.weaponId) },
        bind(WeaponReloadStarted::class) { e, env ->
            mapOf("holder" to env.entity(e.holder), "weaponId" to e.weaponId, "seconds" to e.seconds)
        },
        bind(WeaponReloadFinished::class) { e, env ->
            mapOf("holder" to env.entity(e.holder), "weaponId" to e.weaponId, "magazine" to e.magazine)
        },
        bind(WeaponSwitched::class) { e, env ->
            mapOf("holder" to env.entity(e.holder), "weaponId" to e.weaponId, "slot" to e.slot)
        },
        bind(AmmoChanged::class) { e, env ->
            mapOf(
                "holder" to env.entity(e.holder), "weaponId" to e.weaponId,
                "magazine" to e.magazine, "reserve" to e.reserve,
            )
        },
        bind(WeaponHit::class) { e, env ->
            mapOf(
                "holder" to env.entity(e.holder), "weaponId" to e.weaponId, "target" to env.entity(e.target),
                "point" to copy(e.point), "damage" to e.damage,
            )
        },
        bind(WeaponImpact::class) { e, env ->
            mapOf(
                "source" to env.entityOrNull(e.source), "weaponId" to e.weaponId,
                "target" to env.entityOrNull(e.target), "point" to copy(e.point), "normal" to copy(e.normal),
                "surface" to e.surface,
            )
        },
        bind(FlashWentOff::class) { e, env ->
            mapOf(
                "source" to env.entityOrNull(e.source), "point" to copy(e.point), "radius" to e.radius,
                "seconds" to e.seconds,
            )
        },
        bind(Exploded::class) { e, env ->
            mapOf(
                "source" to env.entityOrNull(e.source), "attacker" to env.entityOrNull(e.attacker),
                "point" to copy(e.point), "normal" to copy(e.normal), "surface" to e.surface, "radius" to e.radius,
            )
        },
        bind(WeaponPickedUp::class) { e, env ->
            mapOf(
                "holder" to env.entity(e.holder), "weaponId" to e.weaponId,
                "ammoItem" to e.ammoItem, "ammo" to e.ammo,
            )
        },
        bind(PauseRequested::class) { e, _ -> mapOf("source" to e.source.name.lowercase()) },
        bind(ContainerOpened::class) { e, env -> mapOf("opener" to env.entity(e.opener), "container" to env.entity(e.container)) },
        bind(InteractionFocusChanged::class) { e, env ->
            mapOf("interactor" to env.entity(e.interactor), "target" to env.entityOrNull(e.target), "promptKey" to e.promptKey)
        },
        bind(InteractEvent::class) { e, env ->
            mapOf("interactor" to env.entity(e.interactor), "target" to env.entity(e.target), "actionId" to e.actionId)
        },
        bind(TrickCompleted::class) { e, _ -> mapOf("trickName" to e.trickName, "score" to e.score, "style" to e.style) },
        bind(MountRecalled::class) { e, env ->
            mapOf("rider" to env.entity(e.rider), "mount" to env.entity(e.mount), "from" to copy(e.from), "to" to copy(e.to))
        },
        bind(BreathChanged::class) { e, env -> mapOf("body" to env.entity(e.body), "fraction" to e.fraction, "warning" to e.warning) },
        bind(SwimSurfaced::class) { e, env -> mapOf("body" to env.entity(e.body)) },
        bind(SwimDived::class) { e, env -> mapOf("body" to env.entity(e.body), "diveIn" to e.diveIn) },
        bind(CharacterTraversalChanged::class) { e, env -> change(e.character, e.from, e.to, env) },
        bind(CharacterPostureChanged::class) { e, env -> change(e.character, e.from, e.to, env) },
        bind(CharacterSwimChanged::class) { e, env -> change(e.character, e.from, e.to, env) },
        bind(CharacterGroundedChanged::class) { e, env ->
            mapOf("character" to env.entity(e.character), "grounded" to e.grounded)
        },
        bind(CharacterMoveRefused::class) { e, env ->
            mapOf("character" to env.entity(e.character), "move" to e.move.name, "reason" to e.reason.name)
        },
        bind(NoiseEvent::class) { e, env ->
            mapOf("position" to copy(e.position), "loudness" to e.loudness, "source" to env.entityOrNull(e.source))
        },
        bind(AiStateChanged::class) { e, env -> AiStateChange(env.entity(e.ai), e.from.name, e.to.name) },
        bind(AiTargetSpotted::class) { e, env -> AiTargetSpottedPayload(env.entity(e.ai), env.entity(e.target)) },
        bind(AchievementProgressed::class) { e, _ -> mapOf("id" to e.id, "value" to e.value, "goal" to e.goal) },
        bind(AchievementUnlocked::class) { e, _ ->
            mapOf(
                "id" to e.definition.id, "titleKey" to e.definition.titleKey,
                "descriptionKey" to e.definition.descriptionKey,
            )
        },
        bind(StatChanged::class) { e, env ->
            mapOf(
                "owner" to (e.owner as? GameObject)?.let { env.entity(it) },
                "stat" to e.stat, "old" to e.old, "new" to e.new,
            )
        },
        bind(CurrencyChanged::class) { e, _ ->
            mapOf("currency" to e.currency, "old" to e.old, "new" to e.new, "delta" to e.delta, "reason" to e.reason)
        },
        bind(CurrencySpendFailed::class) { e, _ ->
            mapOf("currency" to e.currency, "needed" to e.needed, "have" to e.have)
        },
        bind(ShopPurchased::class) { e, _ ->
            mapOf("shop" to e.shop, "itemId" to e.itemId, "quantity" to e.quantity, "cost" to HashMap(e.cost))
        },
        bind(ShopSold::class) { e, _ ->
            mapOf("shop" to e.shop, "itemId" to e.itemId, "quantity" to e.quantity, "gain" to HashMap(e.gain))
        },
        bind(QuestStarted::class) { e, _ -> mapOf("quest" to e.quest.id) },
        bind(QuestCompleted::class) { e, _ -> mapOf("quest" to e.quest.id) },
        bind(QuestFailed::class) { e, _ -> mapOf("quest" to e.quest.id) },
        bind(QuestObjectiveCompleted::class) { e, _ -> mapOf("quest" to e.quest, "objective" to e.objective) },
        bind(QuestObjectiveProgressed::class) { e, _ ->
            mapOf("quest" to e.quest, "objective" to e.objective, "value" to e.value, "goal" to e.goal)
        },
    )

    private val byType: Map<KClass<out GameplayEvent>, GameplayEventBinding<*>> = all.associateBy { it.type }

    /** The event types scripts receive, in table order. */
    val types: List<KClass<out GameplayEvent>> get() = all.map { it.type }

    /** The script event name and payload of [event]; null for a type with no row (a game's own `GameplayEvent`). */
    fun scriptEventOf(event: GameplayEvent, env: ScriptFacadeEnv): Pair<String, Any>? =
        byType[event::class]?.let { event.eventName to it.payloadOf(event, env) }
}
