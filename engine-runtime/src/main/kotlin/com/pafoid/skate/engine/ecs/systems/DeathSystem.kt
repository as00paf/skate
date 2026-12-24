package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.events.DiedEvent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.combat.collapse
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.isWalker
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * A dead character collapses and stays where it died: on the ground its body is stopped, in the air it falls first. An
 * AI collapses through [AiSystem]. The other systems do the rest from [isCorpse]: its input is neutral, its weapons
 * are silent, and living characters walk through it.
 */
class DeathSystem(events: EventSystem) : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(CharacterMotionSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(PhysicsFrameSystem::class)

    private val mortals = query(HealthComponent::class, IPhysicsBody3D::class)

    init {
        events.subscribe<DiedEvent> { died(it.target) }
    }

    private fun died(go: GameObject) {
        if (!isWalker(go)) return
        hold(go)
        if (go.getComponent<AiComponent>()?.enabled != true) collapse(go)
    }

    override fun update(dt: Float) {
        if (!scene.isRunning || scene.isPaused) return
        mortals.forEach { if (isCorpse(it) && isWalker(it)) hold(it) }
    }

    private fun hold(go: GameObject) {
        val body = CharacterBodies.of(go)?.takeIf(CharacterBodies::inWorld) ?: return
        val rides = go.getComponent<MountRiderComponent>()?.let { it.enabled && it.mounted } == true
        if (rides || !stands(go, body)) return
        go.getComponent<LocomotionComponent>()?.let {
            it.speed = 0f
            it.jumpBuffer = 0f
        }
        val velocity = CharacterBodies.velocity(body)
        if (velocity.x != 0f || velocity.z != 0f) body.linearVelocity = Vector3f(0f, velocity.y, 0f)
    }

    private fun stands(go: GameObject, body: IPhysicsBody3D): Boolean =
        go.getComponent<GroundStateComponent>()?.ground?.standing
            ?: ((body as? CharacterBody3D)?.groundState?.standing == true)
}
