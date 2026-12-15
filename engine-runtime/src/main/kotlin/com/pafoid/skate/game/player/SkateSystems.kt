package com.pafoid.skate.game.player

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.characterAnimationOf
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterAnimationSystem
import com.pafoid.skate.engine.ecs.systems.CharacterInputs
import com.pafoid.skate.engine.ecs.systems.CharacterMotionSystem
import com.pafoid.skate.engine.ecs.systems.InputSampleSystem
import com.pafoid.skate.engine.ecs.systems.LocomotionSystem
import com.pafoid.skate.engine.ecs.systems.MountSystem
import com.pafoid.skate.engine.ecs.systems.RespawnSystem
import com.pafoid.skate.engine.ecs.systems.SwimSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.ecs.systems.mountDistance
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.events.TrickCompleted
import com.pafoid.skate.engine.gameplay.RespawnParticipant
import com.pafoid.skate.engine.getComponent
import kotlin.reflect.KClass

private val SKATER = arrayOf(
    PlayerController::class, SkateStateComponent::class, SkateComboComponent::class, SkateTrickInputComponent::class,
    InputStateComponent::class, GroundStateComponent::class, RigidBody3D::class,
)

private inline fun forEachSkater(
    query: Iterable<GameObject>,
    cameras: CameraManager,
    inputSample: InputSampleSystem?,
    block: (GameObject, SkateCharacter, RigidBody3D, () -> CharacterInput) -> Unit,
) = query.forEach { go ->
    val controller = go.getComponent<PlayerController>()?.takeIf { it.enabled } ?: return@forEach
    val skater = SkateCharacter.of(go)?.takeIf { it.skate.enabled } ?: return@forEach
    val input = go.getComponent<InputStateComponent>() ?: return@forEach
    val ground = go.getComponent<GroundStateComponent>() ?: return@forEach
    val body = go.getComponent<RigidBody3D>() ?: return@forEach
    val rider = skater.rider.takeIf { it.enabled }
    block(go, skater, body) { CharacterInputs.build(input, ground, body, cameras.camera, inputSample, rider, controller.aimYaw) }
}

/** Runs after the respawns, before [SkateStateSystem]. */
class SkateIntentSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem? = null,
) : System(priority = ExecutionPriority.DEFAULT) {

    override val runsAfter: List<KClass<out System>> get() = listOf(RespawnSystem::class, InputSampleSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(SkateStateSystem::class)

    private val skaters = query(*SKATER, topLevelOnly = true)

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        forEachSkater(skaters.entities, cameraManager, inputSample) { go, skater, body, input ->
            val rider = skater.rider
            rider.mountDistance = if (rider.enabled) mountDistance(scene, go, rider, body) else Float.NaN
            skater.readIntent(input(), dt)
        }
    }
}

/**
 * Writes the skater's `MotionIntent` (applied by [CharacterMotionSystem], completed by [MountSystem]; [LocomotionSystem]
 * then leaves the skater alone) and its animation request. Also bails and resets skaters for the [RespawnSystem].
 * Each landed air trick publishes [TrickCompleted] (score 0) on [events], so a game can build its own HUD.
 */
class SkateStateSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem? = null,
    private val events: EventSystem? = null,
) : System(priority = ExecutionPriority.DEFAULT), RespawnParticipant {

    // A swimming skater (WaterResponse.SWIM) is moved by SwimSystem; the skate state waits.
    override val runsAfter: List<KClass<out System>> get() = listOf(RespawnSystem::class, SwimSystem::class)
    override val runsBefore: List<KClass<out System>> get() =
        listOf(
            LocomotionSystem::class, CharacterMotionSystem::class, MountSystem::class, CharacterAnimationSystem::class,
        )

    private val skaters = query(*SKATER, topLevelOnly = true)

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        forEachSkater(skaters.entities, cameraManager, inputSample) { go, skater, _, input ->
            if (go.getComponent<SwimComponent>()?.active == true) return@forEachSkater
            val landedBefore = skater.landedTricks
            val motion = skater.advance(input(), dt)
            publishLanded(skater, landedBefore, events)
            CharacterInputs.intentOf(go).set(motion)
            characterAnimationOf(go).let { animation ->
                animation.request(motion)
                skater.writeAnimationParameters(animation::setFloat)
            }
        }
    }

    override fun bail(character: GameObject): Float =
        SkateCharacter.of(character)?.takeIf { it.skate.enabled }?.bail() ?: 0f

    override fun respawned(character: GameObject) {
        SkateCharacter.of(character)?.takeIf { it.skate.enabled }?.respawn()
    }

    companion object {
        /** One [TrickCompleted] when [skater] landed an air trick since it counted [landedBefore]. */
        fun publishLanded(skater: SkateCharacter, landedBefore: Int, events: EventSystem?) {
            if (skater.landedTricks <= landedBefore) return
            skater.lastLanded?.let { events?.publish(TrickCompleted(it.trick.nameKey, 0, 1f)) }
        }
    }
}
