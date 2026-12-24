package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PickupComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.ScatterItem
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.isControlledCharacter
import com.pafoid.skate.engine.events.ContainerOpened
import com.pafoid.skate.engine.events.InteractEvent
import com.pafoid.skate.engine.events.InteractionFocusChanged
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.events.ItemAdded
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.gameplay.interaction.FocusCandidate
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.gameplay.interaction.InteractionFocus
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import java.util.IdentityHashMap

/**
 * Only the character under control has a focus, so another one shows no prompt. A pickup is removed only when all of
 * it went into the inventory. A pickup spawned by a terrain scatter rule is detached first ([ScatterItem.detach]), so
 * the terrain records it `TAKEN` and it never comes back when its chunk reloads. Positions are last frame's world
 * matrices.
 */
class InteractionSystem(
    private val events: EventSystem,
    private val pressed: (GameObject) -> Boolean = { false },
    private val remove: (GameObject) -> Unit = { go -> go.parent?.removeChild(go); go.destroy() },
    private val controlled: (GameObject) -> Boolean = ::isControlledCharacter,
) : System() {

    private val interactors = query(PlayerController::class, Transform::class)
    private val interactables = query(InteractableComponent::class, Transform::class)
    private val focus = IdentityHashMap<GameObject, GameObject?>()
    private val removed = mutableListOf<GameObject>()

    private var pendingOwner: GameObject? = null
    private var added = 0

    init {
        events.subscribe<ItemAdded> { if (it.owner === pendingOwner) added += it.count }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        focus.clear()
    }

    override fun update(dt: Float) {
        val targets = interactables.entities.filter { it.getComponent<InteractableComponent>()?.enabled == true }
        interactors.forEach { interact(it, if (isCorpse(it)) emptyList() else targets) }
        removed.forEach { taken ->
            taken.getComponent<ScatterItem>()?.detach()
            remove(taken)
        }
        removed.clear()
    }

    private fun interact(interactor: GameObject, targets: List<GameObject>) {
        val from = positionOf(interactor)
        val live = targets.filter { it !in removed && offered(it, interactor) }

        live.filter { it.getComponent<PickupComponent>()?.autoPickup == true && inReach(from, it) }.forEach { pickUp(interactor, it) }

        val choices = if (!controlled(interactor)) emptyList()
        else live.filter { it !in removed && it.getComponent<PickupComponent>()?.autoPickup != true }
        val candidates = choices.map {
            FocusCandidate(positionOf(it), it.requireComponent<InteractableComponent>().radius)
        }
        val target = InteractionFocus.choose(from, forwardOf(interactor), candidates).let { choices.getOrNull(it) }
        if (!focus.containsKey(interactor) || focus[interactor] !== target) {
            focus[interactor] = target
            events.publish(InteractionFocusChanged(interactor, target, target?.getComponent<InteractableComponent>()?.promptKey))
        }

        if (target != null && pressed(interactor)) {
            val actionId = target.requireComponent<InteractableComponent>().actionId
            events.publish(InteractEvent(interactor, target, actionId))
            if (actionId == Interaction.PICKUP && target.getComponent<PickupComponent>() != null) pickUp(interactor, target)
            if (actionId == Interaction.OPEN && target.getComponent<InventoryComponent>() != null &&
                interactor.getComponent<InventoryComponent>() != null
            ) {
                events.publish(ContainerOpened(interactor, target))
            }
        }
    }

    private fun offered(target: GameObject, interactor: GameObject): Boolean {
        val required = target.getComponent<InteractableComponent>()?.requiresItem.orEmpty()
        return required.isEmpty() || interactor.getComponent<InventoryComponent>()?.inventory?.contains(required) == true
    }

    private fun inReach(from: Vector3f, target: GameObject) =
        from.distance(positionOf(target)) <= (target.getComponent<InteractableComponent>()?.radius ?: 0f)

    private fun pickUp(interactor: GameObject, target: GameObject) {
        val pickup = target.getComponent<PickupComponent>() ?: return
        if (pickup.count <= 0 || pickup.itemId.isBlank()) return
        pendingOwner = interactor
        added = 0
        try {
            events.publish(InventoryRequest.Add(interactor, pickup.itemId, pickup.count))
        } finally {
            pendingOwner = null
        }
        pickup.count -= added
        if (pickup.count <= 0) removed += target
    }

    private fun positionOf(go: GameObject): Vector3f =
        go.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f()

    /** The object's +Z axis, as characters face +Z at yaw 0. */
    private fun forwardOf(go: GameObject): Vector3f =
        go.getComponent<Transform>()?.worldMatrix?.transformDirection(Vector3f(0f, 0f, 1f)) ?: Vector3f(0f, 0f, 1f)
}
