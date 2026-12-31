package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.RootAxes
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.characterAnimationOf
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.gameplay.traversal.AnimationClipSource
import com.pafoid.skate.engine.gameplay.traversal.ClimbHold
import com.pafoid.skate.engine.gameplay.traversal.ClimbPlanner
import com.pafoid.skate.engine.gameplay.traversal.LedgePlanner
import com.pafoid.skate.engine.gameplay.traversal.PoleGrip
import com.pafoid.skate.engine.gameplay.traversal.Probe
import com.pafoid.skate.engine.gameplay.traversal.Surroundings
import com.pafoid.skate.engine.gameplay.traversal.TraversalBody
import com.pafoid.skate.engine.gameplay.traversal.TraversalDebugDraw
import com.pafoid.skate.engine.gameplay.traversal.TraversalEvent
import com.pafoid.skate.engine.gameplay.traversal.TraversalGoals
import com.pafoid.skate.engine.gameplay.traversal.TraversalInput
import com.pafoid.skate.engine.gameplay.traversal.TraversalLook
import com.pafoid.skate.engine.gameplay.traversal.TraversalPose
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.gameplay.traversal.TraversalStep
import com.pafoid.skate.engine.gameplay.traversal.VaultPlanner
import com.pafoid.skate.engine.gameplay.traversal.poleCycle
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.WeakHashMap
import kotlin.reflect.KClass

/**
 * While a move plays the body is kinematic and placed by it, and [LocomotionSystem] leaves the character alone. Riders
 * on their mount do not start moves. While its [SwimComponent] swims, a character starts no move except a jump at the
 * surface at an edge in reach, which climbs out; swimming then stops, as for any move.
 */
class TraversalSystem(
    private val cameraManager: CameraManager,
    private val inputSample: InputSampleSystem?,
    private val queries: ScenePhysicsQueries,
    /** Null when debug drawing is off (`DebugDrawSettings`). */
    private val debugLines: DebugLines? = null,
) : System() {

    override val runsAfter: List<KClass<out System>> get() = listOf(RespawnSystem::class, InputSampleSystem::class)
    override val runsBefore: List<KClass<out System>> get() =
        listOf(LocomotionSystem::class, CharacterMotionSystem::class, CharacterAnimationSystem::class, IkSetupSystem::class)

    private val step = TraversalStep(queries)
    private val limbBones = WeakHashMap<Skeleton, Map<String, Int>>()
    private val travellers = query(
        TraversalComponent::class, PlayerController::class, InputStateComponent::class, GroundStateComponent::class,
        IPhysicsBody3D::class, nesting = Nesting.OUTERMOST,
    )

    override fun update(dt: Float) {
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
                dropPressed = character.crouch || (c.active && isCorpse(go)), layerMask = mask, exclude = rigid,
            )
            val moved = when (rigid) {
                is RigidBody3D -> RigidBodyTraversal(rigid, ground.footOffset)
                is CharacterBody3D -> CharacterBodyTraversal(rigid)
                else -> return@forEach
            }
            if (c.clipSource == null) c.clipSource = animatorClips(go)
            sense(c, go, moved.feet, traversal, Probe(queries, mask, rigid))
            val swim = go.getComponent<SwimComponent>()?.takeIf { it.active }
            val event = when {
                swim == null || c.active -> step.update(c, moved, traversal, dt)
                swim.state.atSurface && character.jumpPressed ->
                    step.climbOut(c, moved, traversal, swim.climbOutMinHeight, swim.climbOutMaxHeight)
                else -> TraversalEvent.NONE
            }
            drawReading(c, moved.feet, debugLines)
            val ik = go.getComponent<IkSetup>()
            val footOffset = if (rigid is RigidBody3D) ground.footOffset else 0f
            if (c.active) {
                val clip = step.shownClip(c)
                characterAnimationOf(go).request(CharacterMotion(
                    c.poseName, animation = c.animationOf(c.poseName),
                    animationTime = clip?.let { TraversalPose.clipTime(c, it) } ?: Float.NaN,
                    bodyMoves = if (clip == null) RootAxes.NONE else TraversalPose.bodyMoves(c, clip, footOffset),
                ))
            }
            val limbs = limbsOf(go, c, footOffset)
            if (c.active && ik != null) handGoals(c, ik, mask, rigid, limbs, dt)
            if (ik != null) poleGoals(go, c, footOffset, ik)
            if (event == TraversalEvent.FINISHED) TraversalGoals.ALL.forEach { ik?.clearGoal(it) }
            when {
                ik == null -> Unit
                c.headLook.enabled ->
                    ik.setGoal(TraversalGoals.LOOK, TraversalLook.target(moved.feet, traversal.forward, c))
                else -> ik.clearGoal(TraversalGoals.LOOK)
            }
        }
    }

    /** What is over the head and how wide the ground underfoot is, for the on-foot posture and balance. */
    private fun sense(c: TraversalComponent, go: GameObject, feet: Vector3f, traversal: TraversalInput, probe: Probe) {
        c.overhead = if (c.active) Float.NaN else Surroundings.overhead(feet, OVERHEAD_REACH, probe)
        val beam = go.getComponent<LocomotionComponent>()?.postureTuning?.balanceMaxWidth ?: 0f
        val onFoot = !c.active && traversal.grounded
        c.groundWidth = if (onFoot) Surroundings.groundWidth(feet, traversal.forward, beam, probe) else Float.NaN
    }

    /** The hands on the vault, the edge, the bar or the wall. */
    @Suppress("LongParameterList")
    private fun handGoals(
        c: TraversalComponent, ik: IkSetup, mask: Int, rigid: IPhysicsBody3D, limbs: Map<String, Vector3f>, dt: Float,
    ) {
        c.plan?.let { plan ->
            val weight = VaultPlanner.handWeight(plan, c.time)
            ik.setGoal(TraversalGoals.LEFT_HAND, plan.leftHand, weight = weight)
            ik.setGoal(TraversalGoals.RIGHT_HAND, plan.rightHand, weight = weight)
        }
        val hold = c.hold
        if (hold != null) {
            if (c.state == TraversalState.WALL_RUN || c.state == TraversalState.DROP) {
                ik.setGoal(TraversalGoals.LEFT_HAND, hold.leftHand(c.ledgeTuning), weight = 1f)
                ik.setGoal(TraversalGoals.RIGHT_HAND, hold.rightHand(c.ledgeTuning), weight = 1f)
            } else {
                LedgePlanner.goals(hold, c.state, c.time, c.ledgeTuning, queries, mask, rigid)
                    .forEach { ik.setGoal(it.name, it.position, weight = it.weight) }
            }
        }
        c.barHold?.let { bar ->
            val right = LedgePlanner.rightOf(bar.along).mul(c.climbTuning.handSpread)
            ik.setGoal(TraversalGoals.LEFT_HAND, Vector3f(bar.hands).sub(right), weight = 1f)
            ik.setGoal(TraversalGoals.RIGHT_HAND, Vector3f(bar.hands).add(right), weight = 1f)
        }
        c.climbHold?.takeIf { it.pole == null }?.let { climbing ->
            val goals = if (limbs.isEmpty()) {
                ClimbPlanner.goals(climbing, c.climbTuning, queries, mask, rigid)
            } else {
                ClimbPlanner.grips(climbing, limbs, dt, ClimbPlanner.gripProbe(climbing, queries, mask, rigid))
            }
            goals.forEach { ik.setGoal(it.name, it.position, weight = it.weight) }
        }
    }

    private fun poleGoals(go: GameObject, c: TraversalComponent, footOffset: Float, ik: IkSetup) {
        val hold = c.climbHold
        val pole = hold?.pole
        val skeleton = go.getComponent<SkeletonComponent>()?.pose?.skeleton
        if (hold == null || pole == null || skeleton == null) return
        val world = Matrix4f().translation(hold.placed.add(0f, footOffset, 0f)).rotateY(hold.yaw)
            .scale(go.getComponent<Transform>()?.worldMatrix?.getScale(Vector3f()) ?: Vector3f(1f))
        PoleGrip.goals(pole, skeleton, world, c.climbTuning.wallGap, step.poleCycle(c))
            .forEach {
                val goal = ik.setGoal(it.name, it.position, it.rotation, it.weight)
                goal.pole = it.bend
                goal.handShape = it.handShape
            }
    }

    /**
     * Where the clip put the hands and feet last frame, before IK, in the world. Empty when no climb clip poses them:
     * then they go to fixed places on the wall. Seen from the climb's own [ClimbHold.feet], not from the drawn body,
     * which the physics steps shake by some centimetres.
     */
    private fun limbsOf(go: GameObject, c: TraversalComponent, footOffset: Float): Map<String, Vector3f> {
        val hold = c.climbHold?.takeIf { it.pole == null }
        val posed = step.shownClip(c) != null
        val pose = go.getComponent<SkeletonComponent>()?.pose?.takeIf { posed }
        val drawn = go.getComponent<Transform>()?.worldMatrix
        if (hold == null || pose == null || drawn == null) return emptyMap()
        val world = Matrix4f(drawn).setTranslation(hold.feet.x, hold.feet.y + footOffset, hold.feet.z)
        val locals = go.getComponent<Animator>()?.ik?.basePose ?: pose.localTransforms
        val parents = IkPass.parentsOf(pose.skeleton)
        val bones = limbBones.getOrPut(pose.skeleton) { TraversalGoals.limbBones(pose.skeleton) }
        return bones.filterValues { it in locals.indices }.mapValues { (_, bone) ->
            world.transformPosition(IkSolvers.globalOf(parents, locals, bone).getTranslation(Vector3f()))
        }
    }

    /**
     * Read through its skeleton's root bone (the Animator's root-motion bone, else the hips) and the object's scale.
     */
    private fun animatorClips(go: GameObject) = AnimationClipSource(
        clips = { go.getComponent<Animator>()?.animations ?: emptyList() },
        root = {
            val skeleton = go.getComponent<SkeletonComponent>()?.pose?.skeleton
            if (skeleton == null) null else go.getComponent<Animator>()?.rootBone(skeleton) ?: RootBone.resolve(skeleton)
        },
        scale = { go.getComponent<Transform>()?.scale?.y ?: 1f },
        skeleton = { go.getComponent<SkeletonComponent>()?.pose?.skeleton },
    )

    /**
     * Its position is the feet. A character has no kinematic mode, so while a move plays it is placed on the path every
     * frame with the path's velocity (the simulation's gravity in between is undone by the next placement).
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

    companion object {
        /** Metres above the feet: higher ceilings do not matter to the posture. */
        const val OVERHEAD_REACH = 2.5f

        /** With [TraversalComponent.debugDraw] on and no move playing, draws the sensor's last reading from [feet]. */
        fun drawReading(c: TraversalComponent, feet: Vector3f, lines: DebugLines?) {
            if (c.debugDraw && !c.active && lines != null) TraversalDebugDraw.collect(c.lastReading, feet, lines)
        }
    }
}
