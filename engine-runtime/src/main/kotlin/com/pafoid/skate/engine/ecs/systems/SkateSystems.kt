package com.pafoid.skate.engine.ecs.systems
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.characterAnimationOf
import com.pafoid.skate.engine.events.TrickCompleted
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.RespawnParticipant
import com.pafoid.skate.engine.gameplay.skate.player.SkateCharacter
import com.pafoid.skate.engine.gameplay.skate.player.SkateComboComponent
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import kotlin.reflect.KClass

private val SKATER = arrayOf(
    PlayerController::class, SkateStateComponent::class, SkateComboComponent::class, SkateTrickInputComponent::class,
    InputStateComponent::class, GroundStateComponent::class, RigidBody3D::class,
)

private inline fun forEachSkater(
    query: Iterable<GameObject>,
    scene: Scene,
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
    block(go, skater, body) {
        val gravity = CharacterInputs.gravityOn(scene, body)
        CharacterInputs.build(input, ground, body, cameras.camera, inputSample, rider, controller.aimYaw, gravity)
    }
}

/**
 * True when [SkateIntentSystem] reads [go]'s intent this frame (the same checks as its loop), so the skate controller
 * takes [com.pafoid.skate.engine.ecs.components.MountRiderComponent.requested]; [MountSystem] applies it otherwise.
 */
internal fun skateControllerReadsIntent(go: GameObject): Boolean =
    SKATER.all { type -> go.components.any(type::isInstance) } &&
        go.getComponent<PlayerController>()?.enabled == true &&
        SkateCharacter.of(go)?.skate?.enabled == true

/** Runs after the respawns, before [SkateStateSystem]. */
class SkateIntentSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem? = null,
) : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(RespawnSystem::class, InputSampleSystem::class)
    override val runsBefore: List<KClass<out System>> get() = listOf(SkateStateSystem::class)

    @Suppress("SpreadOperator")
    private val skaters = query(*SKATER, nesting = Nesting.OUTERMOST)

    override fun update(dt: Float) {
        forEachSkater(skaters.entities, scene, cameraManager, inputSample) { go, skater, body, input ->
            val rider = skater.rider
            rider.mountDistance = if (rider.enabled) mountDistance(scene, go, rider, body) else Float.NaN
            skater.readIntent(input(), dt)
        }
    }
}

/**
 * Writes the skater's `MotionIntent` (applied by [CharacterMotionSystem], completed by [MountSystem]; [LocomotionSystem]
 * then leaves the skater alone) and its animation request. Also bails and resets skaters for the [RespawnSystem].
 * Each landed air trick publishes [TrickCompleted] (score 0) on [events], each grab one with its points, so a game can
 * build its own HUD.
 */
class SkateStateSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem? = null,
    private val events: EventSystem? = null,
) : System(), RespawnParticipant {

    /** [SwimSystem] moves a swimming skater, [TraversalSystem] one that climbs out; the skate state waits. */
    override val runsAfter: List<KClass<out System>> get() = listOf(RespawnSystem::class, SwimSystem::class)
    override val runsBefore: List<KClass<out System>> get() =
        listOf(
            LocomotionSystem::class, CharacterMotionSystem::class, MountSystem::class, CharacterAnimationSystem::class,
        )

    @Suppress("SpreadOperator")
    private val skaters = query(*SKATER, nesting = Nesting.OUTERMOST)

    override fun update(dt: Float) {
        forEachSkater(skaters.entities, scene, cameraManager, inputSample) { go, skater, body, input ->
            if (go.getComponent<SwimComponent>()?.active == true) {
                skater.bails.end()
                return@forEachSkater
            }
            if (go.getComponent<TraversalComponent>()?.active == true) return@forEachSkater
            val landedBefore = skater.landedTricks
            val motion = skater.advance(input(), dt)
            comeAlong(skater, body)
            publishLanded(skater, landedBefore, events)
            publishGrabs(skater, events)
            CharacterInputs.intentOf(go).set(motion)
            characterAnimationOf(go).let { animation ->
                animation.request(motion)
                skater.writeAnimationParameters(animation::setFloat)
                animation.setBool(SkateStateComponent.P_GOOFY, skater.goofy)
            }
        }
    }

    /** The body of who falls follows his ragdoll; when something holds it back it goes there at once. */
    private fun comeAlong(skater: SkateCharacter, body: RigidBody3D) {
        val lies = skater.skate.bailing.lies(skater.ragdoll) ?: return
        val stands = body.getWorldPosition()
        if (stands.distance(lies.x, stands.y, lies.z) < FAR) return
        CharacterBodies.place(body, lies.sub(0f, LYING, 0f), null, Vector3f())
    }

    override fun bail(character: GameObject): Float =
        SkateCharacter.of(character)?.takeIf { it.skate.enabled }?.bail() ?: 0f

    override fun respawned(character: GameObject) {
        SkateCharacter.of(character)?.takeIf { it.skate.enabled }?.respawn()
    }

    companion object {
        /** Metres. */
        private const val FAR = 1.5f
        private const val LYING = 0.1f

        /** One [TrickCompleted] when [skater] landed an air trick since it counted [landedBefore]. */
        fun publishLanded(skater: SkateCharacter, landedBefore: Int, events: EventSystem?) {
            if (skater.landedTricks <= landedBefore) return
            skater.lastLanded?.let { events?.publish(TrickCompleted(it.trick.nameKey, 0, 1f)) }
        }

        /** One [TrickCompleted] with its points for each grab landed in this step. */
        fun publishGrabs(skater: SkateCharacter, events: EventSystem?) =
            skater.comboState.landedGrabs.forEach { events?.publish(TrickCompleted(it.type.nameKey, it.points, 1f)) }
    }
}
