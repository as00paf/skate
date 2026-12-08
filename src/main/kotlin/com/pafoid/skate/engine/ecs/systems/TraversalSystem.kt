package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.characterAnimationOf
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.gameplay.traversal.ClimbPlanner
import com.pafoid.skate.engine.gameplay.traversal.AnimationClipSource
import com.pafoid.skate.engine.gameplay.traversal.TraversalBody
import com.pafoid.skate.engine.gameplay.traversal.LedgePlanner
import com.pafoid.skate.engine.gameplay.traversal.TraversalEvent
import com.pafoid.skate.engine.gameplay.traversal.TraversalGoals
import com.pafoid.skate.engine.gameplay.traversal.TraversalInput
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.gameplay.traversal.TraversalStep
import com.pafoid.skate.engine.gameplay.traversal.VaultPlanner
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.reflect.KClass

/**
 * Parkour moves of player characters (GPL-55 vault, GPL-56 ledges; ANI-33 §4.4). For each player with a
 * [TraversalComponent], runs [TraversalStep] before on-foot movement: a jump near a vaultable box, or running into one
 * fast enough, starts a vault; a jump near a ledge grabs it. While a move plays the body is kinematic and placed by it,
 * the controller is asked for the move's state (`VAULT`, `GRAB`, `HANG`, `SHIMMY`, `CLIMB_UP`), and
 * [LocomotionSystem] leaves the character alone. With an `IkSetup` (the PARKOUR preset's goals, [TraversalGoals]) the
 * hands reach for the top or the edge, and while hanging the feet go on the wall and the hips against it. The stick
 * (camera-relative, as for walking) shimmies, climbs or drops while hanging; crouch drops. Riders on their mount do not
 * start moves.
 *
 * GPL-61: step-ups, wall runs, drops and climbing (walls and ladders with a `ClimbableComponent`) follow the root
 * movement of their clip in the object's [Animator] ([AnimationClipSource]), bent by the clip's warp windows; the animation
 * asks for the state's variant (`SHIMMY_LEFT`, `WALL_CLIMB_DOWN`). While climbing, the hands and feet go on the wall.
 *
 * GPL-69: while its [SwimComponent] swims, a character starts no move, except a jump at the surface at an edge in
 * reach, which climbs out ([TraversalStep.climbOut]); swimming then stops, as for any move.
 */
class TraversalSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem?,
    private val queries: ScenePhysicsQueries,
) : System(priority = ExecutionPriority.DEFAULT) {

    override val runsAfter: List<KClass<out System>> get() = listOf(RespawnSystem::class, InputSampleSystem::class)
    override val runsBefore: List<KClass<out System>> get() =
        listOf(LocomotionSystem::class, CharacterMotionSystem::class, CharacterAnimationSystem::class, IkSetupSystem::class)

    private val step = TraversalStep(queries)
    private val travellers = query(
        TraversalComponent::class, PlayerController::class, InputStateComponent::class, GroundStateComponent::class,
        IPhysicsBody3D::class, topLevelOnly = true,
    )

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        travellers.forEach { go ->
            if (go.getComponent<PlayerController>()?.enabled != true) return@forEach
            val c = go.getComponent<TraversalComponent>()?.takeIf { it.enabled } ?: return@forEach
            val input = go.getComponent<InputStateComponent>() ?: return@forEach
            val ground = go.getComponent<GroundStateComponent>() ?: return@forEach
            val rigid = CharacterBodies.of(go) ?: return@forEach
            val mask = CharacterBodies.collisionMask(rigid)
            val rider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }
            if (rider?.mounted == true && !c.active) return@forEach

            val character = CharacterInputs.build(input, ground, rigid, cameraManager.camera, inputSample, rider)
            val traversal = TraversalInput(
                forward = MotionMath.directionOfYaw(character.yaw), speed = character.horizontalSpeed,
                grounded = character.grounded, jumpPressed = character.jumpPressed,
                move = MotionMath.cameraRelativeDirection(character.cameraForward, character.cameraRight, character.move)
                    .mul(character.move.length().coerceAtMost(1f)),
                dropPressed = character.crouch, layerMask = mask, exclude = rigid,
            )
            val moved = when (rigid) {
                is RigidBody3D -> RigidBodyTraversal(rigid, ground.footOffset)
                is CharacterBody3D -> CharacterBodyTraversal(rigid)
                else -> return@forEach
            }
            if (c.clipSource == null) c.clipSource = animatorClips(go)
            // GPL-69: a swimmer does no parkour, except climbing out at an edge with a jump at the surface.
            val swim = go.getComponent<SwimComponent>()?.takeIf { it.active }
            val event = when {
                swim == null || c.active -> step.update(c, moved, traversal, dt)
                swim.state.atSurface && character.jumpPressed ->
                    step.climbOut(c, moved, traversal, swim.climbOutMinHeight, swim.climbOutMaxHeight)
                else -> TraversalEvent.NONE
            }
            val ik = go.getComponent<IkSetup>()
            if (c.active) {
                characterAnimationOf(go).request(CharacterMotion(c.poseName, animation = c.animationOf(c.poseName)))
                c.plan?.let { plan ->
                    val weight = VaultPlanner.handWeight(plan, c.time)
                    ik?.setGoal(TraversalGoals.LEFT_HAND, plan.leftHand, weight = weight)
                    ik?.setGoal(TraversalGoals.RIGHT_HAND, plan.rightHand, weight = weight)
                }
                val hold = c.hold
                if (ik != null && hold != null) {
                    if (c.state == TraversalState.WALL_RUN || c.state == TraversalState.DROP) {
                        // The hands on the edge; the clip's IK curves fade them in and out.
                        ik.setGoal(TraversalGoals.LEFT_HAND, hold.leftHand(c.ledgeTuning), weight = 1f)
                        ik.setGoal(TraversalGoals.RIGHT_HAND, hold.rightHand(c.ledgeTuning), weight = 1f)
                    } else {
                        LedgePlanner.goals(hold, c.state, c.time, c.ledgeTuning, queries, mask, rigid)
                            .forEach { ik.setGoal(it.name, it.position, weight = it.weight) }
                    }
                }
                val climbing = c.climbHold
                if (ik != null && climbing != null) {
                    ClimbPlanner.goals(climbing, c.climbTuning, queries, mask, rigid).forEach { ik.setGoal(it.name, it.position, weight = it.weight) }
                }
            }
            if (event == TraversalEvent.FINISHED) TraversalGoals.ALL.forEach { ik?.clearGoal(it) }
        }
    }

    /**
     * The clips of [go]'s [Animator] for traversal moves, read through its skeleton's root bone (the Animator's
     * root-motion bone, else the hips) and the object's scale.
     */
    private fun animatorClips(go: GameObject) = AnimationClipSource(
        clips = { go.getComponent<Animator>()?.animations ?: emptyList() },
        root = {
            val skeleton = go.getComponent<SkeletonComponent>()?.pose?.skeleton
            if (skeleton == null) null else go.getComponent<Animator>()?.rootBone(skeleton) ?: RootBone.resolve(skeleton)
        },
        scale = { go.getComponent<Transform>()?.scale?.y ?: 1f },
    )

    /**
     * A [CharacterBody3D] (GPL-60): its position is the feet. A character has no kinematic mode, so while a move plays
     * it is placed on the path every frame with the path's velocity (the simulation's gravity in between is undone by
     * the next placement).
     */
    private class CharacterBodyTraversal(private val body: CharacterBody3D) : TraversalBody {
        override val feet: Vector3f get() = body.getWorldPosition()
        override var kinematic: Boolean = false

        override fun place(feet: Vector3f, velocity: Vector3f) = CharacterBodies.place(body, feet, null, velocity)

        override fun face(yaw: Float) = body.setRotation(Quaternionf().rotateY(yaw))
    }

    /** A [RigidBody3D] whose origin is [footOffset] above the feet. */
    private class RigidBodyTraversal(private val body: RigidBody3D, private val footOffset: Float) : TraversalBody {
        override val feet: Vector3f get() = body.getWorldPosition().sub(0f, footOffset, 0f)

        override var kinematic: Boolean
            get() = body.rawBody?.isKinematic == true
            set(value) {
                body.rawBody?.let { if (it.isKinematic != value) it.isKinematic = value }
            }

        override fun place(feet: Vector3f, velocity: Vector3f) {
            body.rawBody?.setLocation(Vector3f(feet).add(0f, footOffset, 0f))
            body.linearVelocity = Vector3f(velocity)
        }

        override fun face(yaw: Float) {
            body.setRotation(Quaternionf().rotateY(yaw))
            body.angularVelocity = Vector3f()
        }
    }
}
