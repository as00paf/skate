package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.MotionWarp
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
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.gameplay.traversal.AnimationClipSource
import com.pafoid.skate.engine.gameplay.traversal.ClimbPlanner
import com.pafoid.skate.engine.gameplay.traversal.LedgePlanner
import com.pafoid.skate.engine.gameplay.traversal.LimbPlace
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
import com.pafoid.skate.engine.gameplay.traversal.fliesOn
import com.pafoid.skate.engine.gameplay.traversal.holdFlying
import com.pafoid.skate.engine.gameplay.traversal.leavingPole
import com.pafoid.skate.engine.gameplay.traversal.poleCycle
import com.pafoid.skate.engine.gameplay.traversal.turnedAfter
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector2f
import org.joml.Vector3f
import java.util.WeakHashMap
import kotlin.math.abs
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
            val c = go.getComponent<TraversalComponent>() ?: return@forEach
            if (!c.active || !c.enabled) go.getComponent<CharacterBody3D>()?.held = false
            if (!c.enabled || go.getComponent<PlayerController>()?.enabled != true) return@forEach
            val input = go.getComponent<InputStateComponent>() ?: return@forEach
            val ground = go.getComponent<GroundStateComponent>() ?: return@forEach
            val rigid = CharacterBodies.of(go) ?: return@forEach
            val mask = CharacterBodies.collisionMask(rigid)
            val rider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }
            if (rider?.mounted == true && !c.active) return@forEach

            val character = CharacterInputs.build(input, ground, rigid, cameraManager.camera, inputSample, rider)
            val traversal = TraversalInput(
                forward = MotionMath.directionOfYaw(character.yaw), speed = character.horizontalSpeed,
                grounded = character.grounded, jumpPressed = character.jumpPressed, stick = character.move,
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
            val held = c.state
            val jump = c.jump
            val lean = abs(c.barHold?.angle ?: 0f)
            val swim = go.getComponent<SwimComponent>()?.takeIf { it.active }
            val event = when {
                swim == null || c.active -> step.update(c, moved, traversal, dt)
                swim.state.atSurface && character.jumpPressed ->
                    step.climbOut(c, moved, traversal, swim.climbOutMinHeight, swim.climbOutMaxHeight)
                else -> TraversalEvent.NONE
            }
            drawReading(c, moved.feet, debugLines)
            if (c.active) show(go, c, dt)
            if (jump != null && c.jump == null) go.getComponent<Animator>()?.bodyTurned(c.turnedAfter(jump))
            val ik = go.getComponent<IkSetup>()
            val footOffset = if (rigid is RigidBody3D) ground.footOffset else 0f
            val limbs = limbsOf(go, c, footOffset)
            if (c.active && ik != null) handGoals(c, ik, mask, rigid, limbs, dt)
            if (ik != null) holdGoals(go, c, footOffset, ik)
            if (event == TraversalEvent.FINISHED) {
                TraversalGoals.ALL.forEach { ik?.clearGoal(it) }
                if (lean > 0f) characterAnimationOf(go).nextBlend = UPRIGHT_SECONDS + lean * LEAN_SECONDS
                go.getComponent<LocomotionComponent>()?.let {
                    if (held in LETS_GO) it.pressesUsed(character.crouch)
                    val falls = held in LETS_GO && !traversal.grounded
                    val onTop = held in ONTO_IT && !falls
                    goesOn(it, c.exit?.takeIf { onTop } ?: moved.velocity, falls)
                    if (jump != null) it.fliesOn(moved.velocity, jump)
                    c.presses.handTo(it)
                }
            }
            if (ik != null) lookGoal(c, ik, moved.feet, traversal.forward)
        }
    }

    private fun lookGoal(c: TraversalComponent, ik: IkSetup, feet: Vector3f, forward: Vector3f) {
        if (c.headLook.enabled && c.state != TraversalState.JUMP_BACK) {
            ik.setGoal(TraversalGoals.LOOK, TraversalLook.target(feet, forward, c))
        } else {
            ik.clearGoal(TraversalGoals.LOOK)
        }
    }

    private fun show(go: GameObject, c: TraversalComponent, dt: Float) {
        val clip = step.shownClip(c)
        val behind = dt + DEFAULT_FIXED_TIME_STEP
        characterAnimationOf(go).request(CharacterMotion(
            c.poseName, animation = step.shownName(c),
            animationTime = clip?.let { TraversalPose.clipTime(c, it) } ?: Float.NaN,
            bodyMoves = clip?.let { TraversalPose.bodyMoves(c, it, behind) } ?: RootAxes.NONE,
            blendTime = when {
                c.state == TraversalState.HOP -> EDGE_PUSH_FADE
                c.state != TraversalState.JUMP_BACK -> Float.NaN
                c.hold != null -> if (c.jump?.insteadOfDrop == true) 0f else EDGE_PUSH_FADE
                else -> PUSH_FADE
            },
            eitherFoot = c.state in RUN_INTO,
        ))
        if (c.bodyTurned != 0f) go.getComponent<Animator>()?.bodyTurned(c.bodyTurned)
        c.bodyTurned = 0f
    }

    /** The press that let go is used up: it must not jump or slide again on the ground. */
    private fun LocomotionComponent.pressesUsed(crouch: Boolean) {
        jumpUsed = true
        crouchHeld = crouch
    }

    /**
     * On foot again, from the speed the move [left] him: a climb left on the run speeds up from there. In the air at
     * least half the run he came with. [falls]: the falling pose shows at once, or he would stand in the air for a
     * moment; else he is on the ground, and the jump that took him to the move is over.
     */
    private fun goesOn(locomotion: LocomotionComponent, left: Vector3f, falls: Boolean) {
        val speed = Vector2f(left.x, left.z).length()
        locomotion.speed = if (falls) minOf(locomotion.speed, maxOf(speed, locomotion.speed / 2f)) else speed
        val inAir = locomotion.state == LocomotionState.AIR || locomotion.state == LocomotionState.TAKEOFF
        if (!falls) {
            locomotion.airborneTime = 0f
            locomotion.fallSpeed = 0f
        }
        if (falls == inAir) return
        locomotion.state = if (falls) LocomotionState.AIR else LocomotionState.IDLE
        locomotion.stateTime = 0f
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
        c: TraversalComponent, ik: IkSetup, mask: Int, rigid: IPhysicsBody3D, limbs: Map<String, LimbPlace>, dt: Float,
    ) {
        c.plan?.let { plan ->
            val weight = VaultPlanner.handWeight(plan, c.time)
            ik.setGoal(TraversalGoals.LEFT_HAND, plan.leftHand, weight = weight)
            ik.setGoal(TraversalGoals.RIGHT_HAND, plan.rightHand, weight = weight)
        }
        if (c.holdFlying(ik)) return
        if (c.state == TraversalState.STEP_UP) c.leavingPole(ik)
        val hold = c.hold
        if (hold != null) {
            if (c.state == TraversalState.WALL_RUN || c.state == TraversalState.DROP) {
                val drops = c.state == TraversalState.DROP
                val weight = if (drops) 1f else MotionWarp.progress(RUN_FADED, HANDS_ON_EDGE, c.time)
                ik.setGoal(TraversalGoals.LEFT_HAND, hold.leftHand(c.ledgeTuning), weight = weight)
                ik.setGoal(TraversalGoals.RIGHT_HAND, hold.rightHand(c.ledgeTuning), weight = weight)
            } else {
                val reach = MotionWarp.ease(c.time / HANDS_ON_EDGE)
                val goals = LedgePlanner.goals(hold, c.state, c.time, c.ledgeTuning, queries, mask, rigid)
                c.edgeHands.place(c, hold, step.shownClip(c), goals, dt)
                    .map { goal -> c.grips.firstOrNull { it.name == goal.name }?.toward(goal, reach) ?: goal }
                    .forEach { ik.setGoal(it.name, it.position, it.rotation, it.weight) }
            }
        }
        c.barHold?.let { bar ->
            val spread = c.climbTuning.handSpread
            val weight = MotionWarp.ease(c.time / HANDS_UP_SECONDS)
            ik.setGoal(TraversalGoals.LEFT_HAND, bar.hand(left = true, spread), weight = weight)
            ik.setGoal(TraversalGoals.RIGHT_HAND, bar.hand(left = false, spread), weight = weight)
        }
        c.climbHold?.takeIf { it.pole == null }?.let { climbing ->
            val goals = if (limbs.isEmpty()) {
                ClimbPlanner.goals(climbing, c.climbTuning, queries, mask, rigid)
            } else {
                ClimbPlanner.grips(climbing, limbs, dt, ClimbPlanner.gripProbe(climbing, queries, mask, rigid))
            }
            goals.forEach { ik.setGoal(it.name, it.position, weight = it.weight) }
            c.grips = goals
        }
    }

    /** The hands on the edge he grabs, or the limbs round the pole he holds. */
    private fun holdGoals(go: GameObject, c: TraversalComponent, footOffset: Float, ik: IkSetup) {
        if (c.state == TraversalState.GRAB) return setGrabGoals(go, c, ik)
        val hold = c.climbHold
        val pole = hold?.pole
        val skeleton = go.getComponent<SkeletonComponent>()?.pose?.skeleton
        if (hold == null || pole == null || skeleton == null) return
        val feet = Vector3f(c.placedFeet ?: hold.feet).add(0f, footOffset, 0f)
        val world = Matrix4f().translation(feet).rotateY(hold.yaw)
            .scale(go.getComponent<Transform>()?.worldMatrix?.getScale(Vector3f()) ?: Vector3f(1f))
        c.grips = PoleGrip.goals(pole, skeleton, world, c.climbTuning.wallGap, step.poleCycle(c))
        c.grips.forEach {
            val goal = ik.setGoal(it.name, it.position, it.rotation, it.weight * pole.hold)
            goal.pole = it.bend
            goal.handShape = it.handShape
        }
    }

    /**
     * Where the clip put the hands and feet last frame, before IK, in the world. Empty when no climb clip poses them:
     * then they go to fixed places on the wall. Seen from where the move put the feet, not from the drawn body, which
     * is a step behind.
     */
    private fun limbsOf(go: GameObject, c: TraversalComponent, footOffset: Float): Map<String, LimbPlace> {
        val hold = c.climbHold?.takeIf { it.pole == null }
        val posed = step.shownClip(c) != null
        val pose = go.getComponent<SkeletonComponent>()?.pose?.takeIf { posed }
        val drawn = go.getComponent<Transform>()?.worldMatrix
        if (hold == null || pose == null || drawn == null) return emptyMap()
        val feet = c.placedFeet ?: hold.feet
        val world = Matrix4f(drawn).setTranslation(feet.x, feet.y + footOffset, feet.z)
        val locals = go.getComponent<Animator>()?.ik?.basePose ?: pose.localTransforms
        val parents = IkPass.parentsOf(pose.skeleton)
        val bones = limbBones.getOrPut(pose.skeleton) { TraversalGoals.limbBones(pose.skeleton) }
        fun place(bone: Int) =
            world.transformPosition(IkSolvers.globalOf(parents, locals, bone).getTranslation(Vector3f()))
        return bones.filterValues { it in locals.indices }.mapValues { (_, bone) ->
            val at = place(bone)
            val middle = parents.getOrNull(bone)?.takeIf { it >= 0 }
            val top = middle?.let(parents::getOrNull)?.takeIf { it >= 0 }
            if (middle == null || top == null) return@mapValues LimbPlace(at)
            val joint = place(middle)
            val root = place(top)
            LimbPlace(at, root, root.distance(joint) + joint.distance(at))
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
     * Its position is the feet. While a move plays the body is held where the move puts it every frame.
     */
    private class CharacterBodyTraversal(private val body: CharacterBody3D) : TraversalBody {
        override val feet: Vector3f get() = body.getWorldPosition()
        override var kinematic: Boolean by body::held
        override val velocity: Vector3f get() = body.linearVelocity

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

        override val velocity: Vector3f get() = CharacterBodies.velocity(body)

        override fun place(feet: Vector3f, velocity: Vector3f) =
            CharacterBodies.place(body, Vector3f(feet).add(0f, footOffset, 0f), null, velocity)

        override fun face(yaw: Float) {
            body.setRotation(Quaternionf().rotateY(yaw))
            body.angularVelocity = Vector3f()
        }
    }

    companion object {
        /** Metres above the feet: higher ceilings do not matter to the posture. */
        const val OVERHEAD_REACH = 2.5f

        /** Moves that end in the air. */
        private val LETS_GO = setOf(
            TraversalState.DROP, TraversalState.POLE, TraversalState.BARS, TraversalState.SWING,
            TraversalState.WALL_CLIMB, TraversalState.LADDER, TraversalState.WALL_RUN_SIDE,
            TraversalState.JUMP_BACK,
        )

        /** Moves from a step of his walk or run, which lead with either foot. */
        private val RUN_INTO = setOf(TraversalState.VAULT, TraversalState.WALL_RUN, TraversalState.STEP_UP)

        /** He stands on what he climbed, which may move: his speed on it is what counts. */
        private val ONTO_IT = setOf(TraversalState.CLIMB_UP, TraversalState.STEP_UP, TraversalState.WALL_RUN)

        /** Seconds: over before the hands let go, or the arms of the old pose pull them off the edge. */
        private const val PUSH_FADE = 0.12f

        /** Off an edge he hangs as the push starts; slower, and the feet he draws up go through the wall. */
        private const val EDGE_PUSH_FADE = 0.05f

        /** From the catch of a bar until the hands are on it. */
        private const val HANDS_UP_SECONDS = 0.15f

        /** Into a wall run: the run still shows, and then the hands take the edge. */
        private const val RUN_FADED = 0.15f
        private const val HANDS_ON_EDGE = 0.35f

        /** To stand up in the air after a swing: longer the farther he hangs over, per radian. */
        private const val UPRIGHT_SECONDS = 0.2f
        private const val LEAN_SECONDS = 0.15f

        /** With [TraversalComponent.debugDraw] on and no move playing, draws the sensor's last reading from [feet]. */
        fun drawReading(c: TraversalComponent, feet: Vector3f, lines: DebugLines?) {
            if (c.debugDraw && !c.active && lines != null) TraversalDebugDraw.collect(c.lastReading, feet, lines)
        }
    }
}
