package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.gameplay.trails.TrailWriters
import com.pafoid.skate.engine.getComponent
import kotlin.reflect.KClass

/**
 * Reads which feet came down in this frame, once per character ([GroundStateComponent.feet]), and queues their prints.
 * Runs as the sounds do, which read it next.
 */
class FootContactSystem : System() {
    override val phase = SystemPhase.LATE_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(TransformSystem::class, FootIkSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(AudioSystem::class)
    override val runsWhilePaused get() = true

    private val characters = query(GroundStateComponent::class)
    private var clock = 0f

    override fun update(dt: Float) {
        clock += dt
        characters.forEach { go ->
            go.getComponent<GroundStateComponent>()?.takeIf { it.enabled }?.let { read(go, it, dt) }
        }
    }

    private fun read(go: GameObject, ground: GroundStateComponent, dt: Float) {
        val body = CharacterBodies.of(go)?.takeIf { CharacterBodies.inWorld(it) }
        if (body == null || !ground.isGrounded || !go.isOnItsFeet()) return ground.feet.lift()
        val velocity = CharacterBodies.velocity(body)
        ground.feet.update(go, velocity, dt, clock)
        val writer = go.getComponent<TrailWriterComponent>()?.takeIf { it.enabled && it.feet }
        if (writer == null || scene.replay != null || MotionMath.flatLength(velocity) < writer.minFootSpeed) return
        ground.feet.landed?.forEach { TrailWriters.footfall(writer, it, CharacterBodies.facingOf(go)) }
    }
}

/** Not riding a board or vehicle, nor swimming. */
internal fun GameObject.isOnItsFeet(): Boolean {
    val mounted = getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.mounted == true
    val swim = getComponent<SwimComponent>()?.takeIf { it.enabled }
    return !mounted && (swim == null || swim.state == SwimState.NONE)
}
