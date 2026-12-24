package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.CombatAnimation
import com.pafoid.skate.engine.animation.hold.HoldInput
import com.pafoid.skate.engine.animation.hold.HoldStyle
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.HeldWeaponComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPoseComponent
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.combat.combatAnimationOf
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.gameplay.weapons.WeaponClass
import com.pafoid.skate.engine.gameplay.weapons.WeaponFired
import com.pafoid.skate.engine.gameplay.weapons.WeaponPhase
import com.pafoid.skate.engine.gameplay.weapons.WeaponState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import kotlin.math.hypot

/**
 * Tells the arms of every [WeaponPoseComponent] what its character does: which weapon is out ([stateOf]), how far it
 * is raised, a shot, a reload, a punch. `AnimationSystem` then solves the arms and [WeaponPlacementSystem] puts the
 * weapon in them. An AI without a Weapon Holder aims by its animation state and holds its weapon without an id.
 */
class WeaponPoseSystem(
    events: EventSystem,
    private val stateOf: (WeaponHolderComponent) -> WeaponState?,
) : System() {
    override val runsAfter = listOf(WeaponSystem::class, CombatSystem::class, AiSystem::class, TraversalSystem::class)
    override val runsBefore = listOf(CharacterAnimationSystem::class, IkSetupSystem::class, AnimationSystem::class)

    private val posed = query(WeaponPoseComponent::class, Animator::class)
    private val shots = HashSet<GameObject>()
    private val punches = HashSet<GameObject>()

    init {
        events.subscribe<WeaponFired> { shots += it.holder }
        events.subscribe<AttackRequest> { request ->
            request.attacker?.let { (if (request.kind == AttackKind.RANGED) shots else punches) += it }
        }
    }

    override fun update(dt: Float) {
        posed.forEach { go -> pose(go, dt) }
        shots.clear()
        punches.clear()
    }

    private fun pose(go: GameObject, dt: Float) {
        val component = go.requireComponent<WeaponPoseComponent>()
        go.requireComponent<Animator>().weaponHold = component.hold.takeIf { component.enabled }
        val character = characterOf(go)
        val holder = generateSequence(go) { it.parent }
            .firstNotNullOfOrNull { it.getComponent<WeaponHolderComponent>() }
        val state = holder?.takeIf { it.enabled }?.let(stateOf)
        val held = go.children.firstOrNull {
            val id = it.getComponent<HeldWeaponComponent>()?.weaponId
            if (holder != null) state != null && id == state.definition.id else id?.isEmpty() == true
        }
        component.inHand = held
        if (isCorpse(character)) {
            component.hold.weight = 0f
            return
        }
        val input = inputOf(character, component, held?.getComponent(), state, holder?.gameObject)
        component.motion.update(dt, input, component.hold)
        if (input.punch && character.getComponent<AiComponent>() == null) {
            combatAnimationOf(character)?.trigger(CombatAnimation.MELEE)
        }
    }

    private fun inputOf(
        character: GameObject,
        component: WeaponPoseComponent,
        held: HeldWeaponComponent?,
        state: WeaponState?,
        holder: GameObject?,
    ): HoldInput {
        val base = HoldInput(
            firstPerson = component.firstPerson, stowed = isBusy(character), speed = speedOf(character),
        )
        val sort = state?.definition?.weaponClass ?: held?.weaponClass
        if (sort == null) return base.copy(punch = character in punches)
        val style = HoldStyle.of(sort)
        val shot = character in shots || holder in shots
        val controller = character.getComponent<PlayerController>()
        return base.copy(
            style = style,
            grips = held?.grips() ?: style.grips,
            key = state?.definition?.id ?: nameOf(held, sort),
            drawSeconds = state?.definition?.drawSeconds ?: 0f,
            raised = state?.let { controller?.sights?.raised } ?: raisedByAnimation(character),
            shot = if (shot) KICK + KICK_PER_RECOIL * (state?.definition?.recoil ?: 0f) else 0f,
            reload = state?.let(::reloadOf),
            loaded = state == null || state.magazine > 0,
            aimPitch = controller?.aimPitch?.takeUnless { it.isNaN() } ?: 0f,
        )
    }

    private fun speedOf(character: GameObject): Float =
        CharacterBodies.of(character)?.let(CharacterBodies::velocity)?.let { hypot(it.x, it.z) } ?: 0f

    private fun nameOf(held: HeldWeaponComponent?, sort: WeaponClass): String =
        held?.gameObject?.name.orEmpty().ifEmpty { sort.name }

    private fun reloadOf(state: WeaponState): Float? =
        if (state.phase == WeaponPhase.RELOADING) state.reloadProgress else null

    private fun raisedByAnimation(character: GameObject): Float =
        if (character.getComponent<CharacterAnimationComponent>()?.bools?.get(CombatAnimation.AIM) == true) 1f else 0f

    private fun isBusy(character: GameObject): Boolean =
        character.getComponent<TraversalComponent>()?.let { it.enabled && it.active } == true ||
            character.getComponent<SwimComponent>()?.let { it.enabled && it.active } == true ||
            character.getComponent<MountRiderComponent>()?.let { it.enabled && it.mounted } == true

    private companion object {
        const val KICK = 0.6f
        const val KICK_PER_RECOIL = 0.25f
    }
}

/** The nearest object up from [go] with a body in the physics world, or a controller; else [go]. */
internal fun characterOf(go: GameObject): GameObject = generateSequence(go) { it.parent }
    .firstOrNull { it.getComponent<PlayerController>() != null || CharacterBodies.of(it) != null } ?: go
