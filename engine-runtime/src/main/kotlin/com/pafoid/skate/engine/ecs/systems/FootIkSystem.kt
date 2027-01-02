package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.ik.IkDebugSink
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.ground.GroundMath
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.gameplay.ik.FootIkBinder
import com.pafoid.skate.engine.gameplay.ik.FootIkDebugDraw
import com.pafoid.skate.engine.gameplay.ik.FootPlacement
import com.pafoid.skate.engine.gameplay.ik.LOWEST_STEP
import com.pafoid.skate.engine.gameplay.ik.LiftConfig
import com.pafoid.skate.engine.gameplay.ik.LiftSetting
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.utils.SkeletonMath
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Vector3f
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.reflect.KClass

/**
 * Reads the animated (pre-IK) feet after the frame's animation and sets the leg goals, which [AnimationSystem] solves
 * on the next frame; the feet on a board are solved again at once. The targets are offsets added to the animated feet,
 * so a walk cycle keeps its stride.
 */
class FootIkSystem(private val queries: GroundQueries) : System() {
    override val phase = SystemPhase.LATE_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(TransformSystem::class)

    /** World space; wired by the engine. */
    var debugSink: IkDebugSink? = null

    private val characters = query(
        FootIkComponent::class,
        Animator::class,
        SkeletonComponent::class,
        nesting = Nesting.OUTERMOST,
    )
    private val binders = IdentityHashMap<FootIkComponent, Pair<FootIkBinder, Animator>>()
    private val tmp = Matrix4f()
    private val deck = DeckLock(queries) { scene }
    private val tmpWorldToModel = Matrix4f()

    override fun update(dt: Float) {
        val seen = Collections.newSetFromMap(IdentityHashMap<FootIkComponent, Boolean>())
        characters.forEach { go ->
            val ik = go.getComponent<FootIkComponent>() ?: return@forEach
            val animator = go.getComponent<Animator>() ?: return@forEach
            val skeleton = go.getComponent<SkeletonComponent>() ?: return@forEach
            val world = go.getComponent<Transform>()?.worldMatrix ?: return@forEach
            seen += ik
            val binder = binders.getOrPut(ik) { FootIkBinder() to animator }.first
            binder.bind(animator.ik, skeleton.pose.skeleton, ik.legs, ik.pelvisBone, ik.legStates)
            ik.resolvedPelvis = binder.pelvis?.bone
            step(go, ik, binder, animator, skeleton, world, if (animator.starting) Float.POSITIVE_INFINITY else dt)
            if (animator.starting) solveFirstPose(go, animator, skeleton)
            if (ik.debugDraw) debugSink?.let { FootIkDebugDraw.collect(ik, skeleton.pose.skeleton, skeleton.pose.localTransforms, world, it) }
        }
        binders.entries.removeIf { (ik, entry) -> (ik !in seen).also { gone -> if (gone) entry.first.detach(entry.second.ik) } }
    }

    private fun step(go: GameObject, ik: FootIkComponent, binder: FootIkBinder, animator: Animator, skeletonComponent: SkeletonComponent, world: Matrix4f, dt: Float) {
        val body = CharacterBodies.of(go)
        ik.speed = body?.let(CharacterBodies::velocity)?.let { GroundMath.horizontalLength(it.x, it.z) } ?: 0f
        val grounded = go.getComponent<GroundStateComponent>()?.ground?.standing ?: true
        val mounted = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.mounted == true
        val traversal = go.getComponent<TraversalComponent>()
        val stands = grounded && traversal?.state !in LEAVES_THE_GROUND
        val on = ik.enabled && (!ik.onlyGrounded || stands) && !(ik.notWhileMounted && mounted) && !ik.suspended
        ik.appliedWeight = if (on) ik.weight.coerceIn(0f, 1f) * FootPlacement.speedFactor(ik.speed, ik.activeBelowSpeed, ik.speedFade) else 0f
        ik.frozen = ik.speed > ik.activeBelowSpeed

        if (on && !ik.frozen) {
            probe(go, ik, skeletonComponent, world, dt)
        } else {
            ik.legStates.forEach { it.hasPrevFoot = false; it.swinging = false }
        }
        if (!ik.frozen) ik.sink = FootPlacement.smooth(ik.sink, if (on) ik.sinkDepth.coerceAtLeast(0f) else 0f, dt, ik.smoothing)

        var pelvisWeight = 0f
        ik.legStates.forEachIndexed { i, leg ->
            val constraint = binder.legs.getOrNull(i) ?: return@forEachIndexed
            if (!ik.frozen) leg.offset = FootPlacement.smooth(leg.offset, if (leg.valid) leg.targetOffset else 0f, dt, ik.smoothing)
            leg.weight = FootPlacement.weightStep(leg.weight, if (leg.valid) ik.appliedWeight else 0f, dt, ik.rampSeconds)
            constraint.target.set(0f, leg.offset - ik.sink, 0f)
            if (!ik.frozen) FootPlacement.smoothNormal(leg.normal, if (leg.valid) leg.targetNormal else WORLD_UP, dt, ik.smoothing)
            constraint.endNormal = leg.normal
            constraint.endNormalWeight = ik.footRoll.coerceIn(0f, 1f)
            constraint.maxRollDegrees = ik.maxRollDegrees
            constraint.weight = leg.weight
            pelvisWeight = maxOf(pelvisWeight, leg.weight)
        }
        if (!ik.frozen) {
            val drop = FootPlacement.hipDrop(ik.legStates.filter { it.valid && it.resolved != null }.map { it.offset }, ik.hipDrop, ik.maxHipDrop)
            ik.pelvisOffset = FootPlacement.smooth(ik.pelvisOffset, drop, dt, ik.smoothing)
        }
        binder.pelvis?.let { it.offset.set(0f, ik.pelvisOffset - ik.sink, 0f); it.weight = pelvisWeight }
        tmpWorldToModel.set(world).invert()
        if (deck.lock(go, ik, binder, world, dt)) solveDeckFeet(go, animator, skeletonComponent, binder)
        val moves = traversal?.active == true
        val clipFeet = ik.enabled && !mounted && !ik.suspended && !moves && !keepsItsPose(go, animator)
        val locals = skeletonComponent.pose.localTransforms
        ik.legStates.forEach { it.lift?.undo(locals) }
        if (clipFeet && ik.frozen) binder.keepClip(animator.ik, locals)
        liftFeet(go, ik, clipFeet, world, dt)
    }

    /**
     * [AnimationSystem] solved the legs before the board got its pose of this frame, and a board that turns onto a ramp
     * would then cut through the feet. An inspected clip and a ragdoll keep their own pose.
     */
    private fun solveDeckFeet(
        go: GameObject, animator: Animator, skeletonComponent: SkeletonComponent, binder: FootIkBinder,
    ) {
        if (keepsItsPose(go, animator)) return
        val pose = skeletonComponent.pose
        val legs = binder.deck.filterNotNull()
        val again = IkPass.solveAgain(
            animator.ik, pose.skeleton, pose.localTransforms, tmpWorldToModel, legs, binder.deckPelvis,
        )
        if (!again) return
        SkeletonMath.buildSkinMatrices(pose, skeletonComponent.matrixPalette)
        skeletonComponent.markPaletteDirty()
    }

    /**
     * At a run the ground under a foot changes by centimetres a frame, so the feet are lifted in the pose about to be
     * shown and not in the next one. Bounces do not count as leaving the ground: a foot in the air is not touched anyway.
     */
    private fun liftFeet(go: GameObject, ik: FootIkComponent, on: Boolean, world: Matrix4f, dt: Float) {
        val shown = go.getComponent<SkeletonComponent>() ?: return
        val locals = shown.pose.localTransforms
        val faded = 1f - FootPlacement.speedFactor(ik.speed, ik.activeBelowSpeed, ik.speedFade)
        val goal = if (on) ik.weight.coerceIn(0f, 1f) * faded else 0f
        val setting by lazy(LazyThreadSafetyMode.NONE) { if (on) liftSetting(go, ik, world) else null }
        var moved = false
        ik.legStates.forEach { leg ->
            val lift = leg.lift ?: return@forEach
            lift.lift.fade(goal, dt, ik.rampSeconds)
            if (lift.lift.strength > 0f && lift.apply(locals, world, tmpWorldToModel, setting, dt)) moved = true
        }
        if (!moved) return
        SkeletonMath.buildSkinMatrices(shown.pose, shown.matrixPalette)
        shown.markPaletteDirty()
    }

    private fun liftSetting(go: GameObject, ik: FootIkComponent, world: Matrix4f): LiftSetting {
        val body = CharacterBodies.of(go)
        val mask = body?.let(CharacterBodies::collisionMask) ?: -1
        val pitch = Math.toRadians((ik.maxRollDegrees * ik.footRoll.coerceIn(0f, 1f)).toDouble()).toFloat()
        val state = go.getComponent<GroundStateComponent>()
        return LiftSetting(
            world.getTranslation(Vector3f()),
            state?.ground?.normal ?: WORLD_UP,
            (body as? CharacterBody3D)?.groundVelocity ?: Vector3f(),
            LiftConfig(liftReach(ik, state), pitch, ik.swingSpeed),
            rise = { seconds -> state?.let { riseIn(it, body, seconds) } ?: 0f },
        ) { from, to -> queries.raycast(from, to, mask, body) }
    }

    /**
     * The whole body is raised onto a step higher than its ground probe takes. Until it is up there, that step is no
     * ground for the feet: a leading foot would jump by the height the body rises anyway.
     */
    private fun liftReach(ik: FootIkComponent, state: GroundStateComponent?): Float {
        if (state == null) return ik.maxReach
        val stride = state.config.stepHeight + LOWEST_STEP
        return if (state.climb.height > stride) LOWEST_STEP else minOf(ik.maxReach, stride)
    }

    /** Metres the body moves up in the next [seconds]; it sinks no further than the ground. */
    private fun riseIn(state: GroundStateComponent, body: IPhysicsBody3D?, seconds: Float): Float {
        val velocity = body?.let(CharacterBodies::velocity) ?: return 0f
        val climb = state.climb
        return if (climb.active) {
            val speed = GroundMath.horizontalLength(velocity.x, velocity.z)
            val rise = climb.velocity(speed, seconds, state.config.maxSnapSpeed) * seconds
            minOf(rise, climb.remaining.coerceAtLeast(0f))
        } else {
            val lowest = if (state.ground.found) -state.ground.distance.coerceAtLeast(0f) else 0f
            (velocity.y * seconds).coerceAtLeast(lowest)
        }
    }

    /** The feet stand on the ground in the first frame already instead of moving there in the next ones. */
    private fun solveFirstPose(go: GameObject, animator: Animator, skeletonComponent: SkeletonComponent) {
        if (keepsItsPose(go, animator)) return
        val pose = skeletonComponent.pose
        val fresh = animator.ik.basePose == null
        IkPass.run(animator.ik, pose.skeleton, pose.localTransforms, tmpWorldToModel, sourceFresh = fresh)
        SkeletonMath.buildSkinMatrices(pose, skeletonComponent.matrixPalette)
        skeletonComponent.markPaletteDirty()
    }

    /** The floor is the model origin (the animation's ground). */
    private fun probe(go: GameObject, ik: FootIkComponent, skeletonComponent: SkeletonComponent, world: Matrix4f, dt: Float) {
        val body = CharacterBodies.of(go)
        val mask = body?.let(CharacterBodies::collisionMask) ?: -1
        val carried = (body as? CharacterBody3D)?.groundVelocity
        val pose = skeletonComponent.pose
        val skeleton = pose.skeleton
        val animated = go.getComponent<Animator>()?.ik?.sourcePose
        val locals = animated?.takeIf { it.size == pose.localTransforms.size } ?: pose.localTransforms
        val parents = IkPass.parentsOf(skeleton)
        val floorY = world.m31()
        ik.legStates.forEach { leg ->
            val bone = leg.resolved?.let { skeleton.getBoneByName(it.endBone) }?.index ?: return@forEach
            val foot = world.transformPosition(IkSolvers.globalOf(parents, locals, bone, tmp).getTranslation(Vector3f()))
            val velocity = if (leg.hasPrevFoot && dt > 0f) Vector3f(foot).sub(leg.prevFoot).div(dt) else Vector3f()
            if (leg.hasPrevFoot && carried != null) velocity.sub(carried)
            leg.prevFoot.set(foot)
            leg.hasPrevFoot = true
            val ahead = Vector3f()
            val swinging = FootPlacement.landingPoint(foot, velocity, ik.swingLookahead, ik.maxLookahead, FootPlacement.swingThreshold(ik.swingSpeed, ik.speed), ahead)
            FootPlacement.probeSwing(foot, ahead.takeIf { swinging }, floorY, ik.probeUp, ik.probeDown, ik.maxReach, leg) { from, to ->
                queries.raycast(from, to, mask, body)
            }
        }
    }
}

/** Moves that start on the ground and take his feet off it by themselves. */
private val LEAVES_THE_GROUND = setOf(TraversalState.GET_DOWN, TraversalState.STEP_UP)

/** An inspected clip and a ragdoll show their own pose, which IK leaves alone. */
internal fun keepsItsPose(go: GameObject, animator: Animator): Boolean {
    val ragdoll = go.getComponent<RagdollComponent>()?.state ?: RagdollState.ANIMATED
    return animator.inspectorClip != null || ragdoll != RagdollState.ANIMATED
}
