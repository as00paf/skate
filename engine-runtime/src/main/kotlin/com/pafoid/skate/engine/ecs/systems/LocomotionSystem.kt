package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.CombatAnimation
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.characterAnimationOf
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.LocomotionStep
import com.pafoid.skate.engine.gameplay.PushOff
import com.pafoid.skate.engine.gameplay.STANDARD_GRAVITY
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.gameplay.weapons.AimDownSights
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import org.joml.Vector2f
import org.joml.Vector3f

/** A player whose `MotionIntent` a game system already wrote this frame is skipped. */
class LocomotionSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem? = null,
    private val events: EventSystem? = null,
) : System() {

    private val step = LocomotionStep()
    private val walkers = query(
        PlayerController::class, LocomotionComponent::class, GroundStateComponent::class, InputStateComponent::class,
        IPhysicsBody3D::class, nesting = Nesting.OUTERMOST,
    )

    override fun update(dt: Float) {
        walkers.forEach { go ->
            val controller = go.getComponent<PlayerController>() ?: return@forEach
            if (!controller.enabled) return@forEach
            val locomotion = go.getComponent<LocomotionComponent>()?.takeIf { it.enabled } ?: return@forEach
            if (movedByAnother(go)) {
                leave(locomotion)
                return@forEach
            }
            val ground = go.getComponent<GroundStateComponent>() ?: return@forEach
            val input = go.getComponent<InputStateComponent>() ?: return@forEach
            val body = CharacterBodies.of(go) ?: return@forEach

            val character = CharacterInputs.build(
                input, ground, body, cameraManager.camera, inputSample, faceYaw = controller.aimYaw,
                gravity = gravityOn(body),
            ).let { surroundings(go, it) }.let { aimed(it, controller.sights, locomotion) }
                .let { striding(go, it, locomotion) }
            val before = locomotion.state
            val motion = step.update(locomotion, character, dt)
            locomotion.stepped = false
            (body as? CharacterBody3D)?.crouching = motion.crouch
            noise(go, locomotion, before, dt)
            CharacterInputs.intentOf(go).set(motion)
            if (isCorpse(go)) return@forEach
            val animation = characterAnimationOf(go)
            animation.request(motion)
            controller.aimPitch.takeUnless { it.isNaN() }?.let { animation.setFloat(CombatAnimation.AIM_PITCH, it) }
        }
    }

    /** With the weapon up nobody runs, not even a stick pushed all the way. */
    private fun aimed(input: CharacterInput, sights: AimDownSights, locomotion: LocomotionComponent): CharacterInput {
        if (sights.raised == 0f) return input
        val length = input.move.length()
        val walk = locomotion.runInputThreshold * WALK_TILT
        val move = if (input.digitalMove || length <= walk) input.move else Vector2f(input.move).mul(walk / length)
        return input.copy(move = move, sprint = false, moveScale = sights.moveScale)
    }

    /**
     * What the traversal probes found over the head and under the feet, for the posture and balance. In the air after a
     * jump back, a stick still held at the wall does not steer.
     */
    private fun surroundings(go: GameObject, input: CharacterInput): CharacterInput {
        val around = go.getComponent<TraversalComponent>() ?: return input
        val move = if (around.heldStick == null || input.grounded) input.move else Vector2f()
        return input.copy(move = move, overheadClearance = around.overhead, groundWidth = around.groundWidth)
    }

    /** A skater's own system already walked him with these rules: then his jump goes on. */
    private fun leave(locomotion: LocomotionComponent) {
        if (!locomotion.stepped) step.interrupt(locomotion)
        locomotion.stepped = false
    }

    private fun movedByAnother(go: GameObject) =
        go.getComponent<MotionIntent>()?.pending == true || go.getComponent<TraversalComponent>()?.active == true

    /** The leg in front as he jumps; read from the pose only then. */
    private fun striding(go: GameObject, input: CharacterInput, locomotion: LocomotionComponent): CharacterInput {
        val jumps = input.jumpPressed || locomotion.jumpBuffer > 0f
        val pose = go.getComponent<SkeletonComponent>()?.pose?.takeIf { jumps } ?: return input
        fun foot(bone: HumanoidBone): Vector3f? = pose.skeleton.getAllBones()
            .firstOrNull { HumanoidBone.fromName(it.name) == bone }
            ?.let { pose.globalTransforms[it.index].getTranslation(Vector3f()) }
        val left = foot(HumanoidBone.LEFT_FOOT)
        val right = foot(HumanoidBone.RIGHT_FOOT)
        val leftLeads = left == null || right == null || PushOff.leftKneeLeads(left, right)
        return input.copy(leftKneeLeads = leftLeads)
    }

    /** The scene's gravity strength times [body]'s own gravity scale. */
    private fun gravityOn(body: IPhysicsBody3D): Float {
        val world = scene.getComponent<ScenePhysicsComponent>()?.gravity?.length() ?: STANDARD_GRAVITY
        val scale = when (body) {
            is RigidBody3D -> body.gravityScale
            is CharacterBody3D -> body.gravityScale
            else -> 1f
        }
        return world * scale
    }

    private fun noise(go: GameObject, locomotion: LocomotionComponent, before: LocomotionState, dt: Float) {
        val events = events ?: return
        val now = locomotion.state
        if (before == LocomotionState.AIR && now != LocomotionState.AIR && now != LocomotionState.TAKEOFF && locomotion.landNoise > 0f) {
            events.publish(NoiseEvent(CharacterBodies.positionOf(go), locomotion.landNoise, go))
        }
        if (now != LocomotionState.RUN) {
            locomotion.strideNoiseIn = 0f
            return
        }
        locomotion.strideNoiseIn -= dt
        if (locomotion.strideNoiseIn > 0f) return
        locomotion.strideNoiseIn += STRIDE_SECONDS
        if (locomotion.runNoise > 0f) events.publish(NoiseEvent(CharacterBodies.positionOf(go), locomotion.runNoise, go))
    }
}

private const val STRIDE_SECONDS = 0.4f

/** Just under the run threshold, whatever the rounding. */
private const val WALK_TILT = 0.999f
