package com.pafoid.skate.engine.gameplay.weapons

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPickupComponent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f

/** Turns the weapon in hand into a pickup on the ground, with the rounds still loaded in it. */
internal class WeaponDrops(
    private val queries: () -> ScenePhysicsQueries?,
    private val spawn: (String) -> GameObject?,
) {
    /** The pickup, for the caller to add to the scene. [holder] no longer has the weapon. */
    fun drop(character: GameObject, holder: WeaponHolderComponent, state: WeaponState): GameObject {
        val definition = state.definition
        holder.weapons.remove(definition.id)
        holder.states.remove(definition.id)
        holder.magazines.remove(definition.id)
        holder.active = holder.active.coerceIn(0, holder.weapons.lastIndex.coerceAtLeast(0))

        val go = definition.dropPrefab.takeIf { it.isNotBlank() }?.let(spawn) ?: GameObject("Dropped ${definition.id}")
        val transform = go.getComponent<Transform>() ?: Transform().also { go.addComponent(it) }
        transform.translation.set(restingPlace(character))
        transform.worldMatrix.setTranslation(transform.translation)
        val pickup = go.getComponent<WeaponPickupComponent>() ?: WeaponPickupComponent().also { go.addComponent(it) }
        pickup.weaponId = definition.id
        pickup.loadedRounds = state.magazine
        return go
    }

    private fun restingPlace(character: GameObject): Vector3f {
        val feet = CharacterBodies.positionOf(character)
        val from = Vector3f(feet).add(0f, PROBE_UP, 0f)
        val to = Vector3f(feet).sub(0f, PROBE_DOWN, 0f)
        val ground = queries()?.raycast(from, to, ALL_LAYERS, CharacterBodies.of(character))?.point ?: feet
        return Vector3f(ground).add(0f, LIFT, 0f)
    }

    private companion object {
        const val PROBE_UP = 0.5f
        const val PROBE_DOWN = 50f

        /** Metres above the ground, so a thin model does not sink into it. */
        const val LIFT = 0.12f
    }
}
