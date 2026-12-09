package com.pafoid.skate.game.player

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
import com.pafoid.skate.engine.gameplay.RespawnParticipant
import com.pafoid.skate.engine.getComponent
import kotlin.reflect.KClass

/** The components every skater system queries. */
private val SKATER = arrayOf(
    PlayerController::class, SkateStateComponent::class, SkateComboComponent::class, SkateTrickInputComponent::class,
    InputStateComponent::class, GroundStateComponent::class, RigidBody3D::class,
)

/** Calls [block] for each enabled skater of [query] with its components, body and a builder of this frame's input. */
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

/**
 * What each skater asks for this frame (GPL-40e §2.2, step 2): reads its [InputStateComponent] actions (filled by
 * [InputSampleSystem]) through [SkateCharacter.readIntent]: the mount toggle against the distance to its board
 * (written to the `MountRiderComponent`), the skate input context while riding, the control scheme's tricks
 * ([SkateTrickInputComponent]) and the [SkateStateComponent.intent]. Runs after the respawns, before
 * [SkateStateSystem].
 */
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
 * The skater's state machine (GPL-40e §2.2, step 5, replaces `SkateBehavior`): applies the mount request, walks off
 * the board ([SkateCharacter.locomotion]) or rides ([SkateStep]), writes the result as the skater's `MotionIntent`
 * (applied by [CharacterMotionSystem], completed by [MountSystem]; [LocomotionSystem] then leaves the skater alone)
 * and its animation request and parameters on its `CharacterAnimationComponent` (applied by [CharacterAnimationSystem]). Also bails and resets skaters for the
 * [RespawnSystem] ([RespawnParticipant]).
 */
class SkateStateSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem? = null,
) : System(priority = ExecutionPriority.DEFAULT), RespawnParticipant {

    // GPL-67: a swimming skater (WaterResponse.SWIM) is moved by SwimSystem; the skate state waits.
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
            val motion = skater.advance(input(), dt)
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
}
