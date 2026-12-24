package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.combat.Exposure
import com.pafoid.skate.engine.gameplay.weapons.Flash
import com.pafoid.skate.engine.gameplay.weapons.FlashWentOff
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Vector3f

/** Where someone looks from and along (unit). */
data class LookFrom(val eye: Vector3f, val forward: Vector3f)

/**
 * A [FlashWentOff] whites out the player's screen ([whiteOut] takes a strength and seconds) and blinds AIs, by how
 * near it is and how straight they look at it. Walls stop it; characters do not.
 */
class FlashSystem(
    events: EventSystem,
    private val queries: () -> ScenePhysicsQueries?,
    private val view: () -> LookFrom?,
    private val whiteOut: (Float, Float) -> Unit,
) : System() {

    private val ais = query(AiComponent::class, Transform::class)

    init {
        events.subscribe<FlashWentOff>(::blind)
    }

    private fun blind(flash: FlashWentOff) {
        val seen = view()?.let { strength(flash, it, flash.point) } ?: 0f
        if (seen > 0f) whiteOut(seen, flash.seconds * seen)
        ais.entities.forEach { go ->
            val ai = go.getComponent<AiComponent>()?.takeIf { it.enabled } ?: return@forEach
            val eye = CharacterBodies.positionOf(go).add(0f, ai.brain.tuning.eyeHeight, 0f)
            val level = Vector3f(flash.point.x, eye.y, flash.point.z)
            val blinded = strength(flash, LookFrom(eye, levelFacing(go)), level)
            if (blinded > 0f) ai.blind(flash.seconds * blinded)
        }
    }

    /** An AI looks level, so [lookedAt] is the flash at its eye height: one at its feet still blinds it. */
    private fun strength(flash: FlashWentOff, from: LookFrom, lookedAt: Vector3f): Float {
        val strength = Flash.strength(from.eye, from.forward, lookedAt, flash.radius)
        val open = strength > 0f && queries()?.let { Exposure.isOpen(it, flash.point, from.eye) } != false
        return if (open) strength else 0f
    }

    private fun levelFacing(go: GameObject): Vector3f {
        val facing = CharacterBodies.facingOf(go).setComponent(1, 0f)
        return if (facing.lengthSquared() > 0f) facing.normalize() else facing.set(0f, 0f, 1f)
    }
}
