package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.ik.IkDebugSink
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.gameplay.ik.DeckFeet
import com.pafoid.skate.engine.gameplay.ik.FootIkBinder
import com.pafoid.skate.engine.gameplay.ik.FootIkDebugDraw
import com.pafoid.skate.engine.gameplay.ik.FootIkLeg
import com.pafoid.skate.engine.gameplay.ik.FootPlacement
import com.pafoid.skate.engine.gameplay.ik.PushStride
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.sqrt
import kotlin.reflect.KClass

/**
 * Reads the animated (pre-IK) feet after the frame's animation and sets the leg goals, which [AnimationSystem] solves
 * on the next frame. The targets are offsets added to the animated feet, so a walk cycle keeps its stride.
 */
class FootIkSystem(private val queries: GroundQueries) : System(priority = ExecutionPriority.DEFAULT) {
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
    private val boardFrame = Quaternionf()
    private val tmpScale = Vector3f()
    private val tmpSocket = Vector3f()
    private val tmpWorldToModel = Matrix4f()

    /** For the rider's motion over one frame. */
    private val lastPosition = IdentityHashMap<FootIkComponent, Vector3f>()

    override fun update(dt: Float) {
        if (!scene.isRunning) return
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
            step(go, ik, binder, animator, skeleton, world, dt)
            if (ik.debugDraw) debugSink?.let { FootIkDebugDraw.collect(ik, skeleton.pose.skeleton, skeleton.pose.localTransforms, world, it) }
        }
        binders.entries.removeIf { (ik, entry) -> (ik !in seen).also { gone -> if (gone) entry.first.detach(entry.second.ik) } }
        lastPosition.keys.retainAll(seen)
    }

    private fun step(go: GameObject, ik: FootIkComponent, binder: FootIkBinder, animator: Animator, skeletonComponent: SkeletonComponent, world: Matrix4f, dt: Float) {
        val body = go.getComponent<RigidBody3D>()
        ik.speed = body?.linearVelocity?.let { sqrt(it.x * it.x + it.z * it.z) } ?: 0f
        val grounded = go.getComponent<GroundStateComponent>()?.ground?.standing ?: true
        val mounted = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.mounted == true
        val on = ik.enabled && (!ik.onlyGrounded || grounded) && !(ik.notWhileMounted && mounted) && !ik.suspended
        ik.appliedWeight = if (on) ik.weight.coerceIn(0f, 1f) * FootPlacement.speedFactor(ik.speed, ik.activeBelowSpeed, ik.speedFade) else 0f
        ik.frozen = ik.speed > ik.activeBelowSpeed

        if (on && !ik.frozen) probe(ik, animator, skeletonComponent, world, body, dt)
        else ik.legStates.forEach { it.hasPrevFoot = false; it.swinging = false }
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
        deckLock(go, ik, binder, world, dt)
    }

    /**
     * Deck goals are absolute, so the clip's own foot motion cannot lift a foot off the board. They go to the constraints
     * in model space: set after this frame's animation and solved on the next, a world goal would lie a frame behind
     * the board. The planted push spot, which stays put in the world, is shifted back by the rider's last motion.
     */
    private fun deckLock(go: GameObject, ik: FootIkComponent, binder: FootIkBinder, world: Matrix4f, dt: Float) {
        val rider = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled && it.mounted }
        val mount = rider?.takeIf { ik.deckLock }?.let { findMountObject(scene, it.mountTargetName, go) }
        val board = mount?.getComponent<Transform>()?.worldMatrix
        val frame = board?.let { DeckFeet.frame(it, rider.mountSpin, ik.deckFollowSpin, boardFrame) }
        val scale = world.getScale(tmpScale).y
        ik.pushCycle = if (frame != null && ik.pushStep) pushCycle(ik, go.getComponent<Animator>()) else -1f
        ik.pushStepPhase = PushStride.phase(ik.pushCycle, ik.pushTiming)
        val position = world.getTranslation(Vector3f())
        val motion = lastPosition[ik]?.let { Vector3f(position).sub(it) }?.takeIf { frame != null } ?: Vector3f()
        lastPosition.getOrPut(ik) { Vector3f() }.set(position)
        val worldToModel = tmpWorldToModel.set(world).invert()
        val frontLeg = ik.legStates.filterIndexed { i, leg -> isFrontFoot(ik, leg, i) }.firstOrNull()
        val frontAnkle = frontLeg?.ankleHeight ?: 0f
        val vacated = if (frame != null && ik.pushWithFrontFoot && ik.pushCycle >= 0f) {
            deckGoal(mount, frame, front = true, ik, frontAnkle * scale)
        } else {
            null
        }
        val riderForward = world.transformDirection(Vector3f(0f, 0f, 1f)).normalize()
        val toeSide = DeckFeet.toeSide(riderForward, boardFrame.transform(Vector3f(1f, 0f, 0f)), ik.leftFootForward)
        ik.legStates.forEachIndexed { i, leg ->
            val constraint = binder.deck.getOrNull(i) ?: return@forEachIndexed
            val front = isFrontFoot(ik, leg, i)
            val gameplay = if (front) ik.frontFootDeckWeight else ik.backFootDeckWeight
            leg.deckWeight = FootPlacement.weightStep(leg.deckWeight, if (frame != null) ik.deckLockWeight.coerceIn(0f, 1f) * gameplay.coerceIn(0f, 1f) else 0f, dt, ik.rampSeconds)
            if (frame != null) {
                leg.deckGoal.set(deckGoal(mount, frame, front, ik, leg.ankleHeight * scale))
                val pushing = front == ik.pushWithFrontFoot
                if (!pushing && vacated != null) {
                    leg.deckGoal.lerp(vacated, PushStride.groundBlend(ik.pushCycle, ik.pushTiming))
                }
                DeckFeet.lift(frame, ik.deckLift, if (front) ik.frontFootFlick * toeSide else 0f, leg.deckGoal)
                constraint.target.set(leg.deckGoal)
                val deckNormal = frame.transform(Vector3f(WORLD_UP))
                constraint.endNormal = deckNormal
                constraint.endNormalWeight = ik.footRoll.coerceIn(0f, 1f)
                constraint.maxRollDegrees = DECK_MAX_ROLL
                if (pushing) {
                    val ankle = leg.ankleHeight * scale
                    pushStep(go, ik, leg, i, board, frame, world, ankle, motion, constraint.target, deckNormal)
                }
                worldToModel.transformPosition(constraint.target)
                worldToModel.transformDirection(deckNormal).normalize()
            } else {
                leg.pushHeld = false
            }
            constraint.weight = leg.deckWeight
        }
    }

    private fun deckGoal(
        mount: GameObject, frame: Quaternionf, front: Boolean, ik: FootIkComponent, ankle: Float,
    ): Vector3f {
        val out = Vector3f()
        val board = checkNotNull(mount.getComponent<Transform>()) { "a deck mount has a Transform" }.worldMatrix
        val socket = socketPosition(mount, if (front) DeckFeet.FRONT_FOOT_SOCKET else DeckFeet.BACK_FOOT_SOCKET)
        return if (socket != null) {
            DeckFeet.socketGoal(board, frame, socket, ankle, out)
        } else {
            val along = if (front) ik.deckFrontFoot else -ik.deckBackFoot
            DeckFeet.footGoal(board, frame, along, ik.deckHeight, ankle, out)
        }
    }

    private fun socketPosition(mount: GameObject, name: String): Vector3f? {
        fun find(go: GameObject): GameObject? {
            for (child in go.children) {
                if (child.name == name) return child
                find(child)?.let { return it }
            }
            return null
        }
        return find(mount)?.getComponent<Transform>()?.worldMatrix?.getTranslation(tmpSocket)
    }

    /** -1 when not pushing. The animator's cycle is shifted so it starts when the clip's foot leaves the deck. */
    private fun pushCycle(ik: FootIkComponent, animator: Animator?): Float {
        if (ik.pushPhase >= 0f) return ik.pushPhase
        val machine = animator?.stateMachine
        val clip = animator?.currentAnimation?.name
        val clipCycle = when {
            machine != null -> PushStride.cycle(machine.currentState, machine.normalizedTime, ik.pushState, ik.pushPhase)
            clip != null && ik.pushState.isNotEmpty() && clip.contains(ik.pushState, ignoreCase = true) ->
                PushStride.cycle(ik.pushState, animator.normalizedTime, ik.pushState, ik.pushPhase)
            else -> -1f
        }
        return PushStride.shift(clipCycle, ik.pushStart)
    }

    /**
     * With no ground under the spot (over a gap) the foot stays on the deck. The spot is taken back by [motion] so it is
     * still the same world spot when the next frame solves it in model space.
     */
    private fun pushStep(
        go: GameObject, ik: FootIkComponent, leg: FootIkLeg, index: Int, board: Matrix4f, frame: Quaternionf,
        world: Matrix4f, ankle: Float, motion: Vector3f, target: Vector3f, normal: Vector3f,
    ) {
        val timing = ik.pushTiming
        val phase = ik.pushStepPhase
        if (phase == PushStride.Phase.DECK) { leg.pushHeld = false; return }
        val boardRight = frame.transform(Vector3f(1f, 0f, 0f))
        val riderForward = world.transformDirection(Vector3f(0f, 0f, 1f)).normalize()
        val riderRight = world.transformDirection(Vector3f(1f, 0f, 0f)).normalize()
        val legSide = leg.resolved?.let { HumanoidBone.fromName(it.endBone) }?.name?.let { if (it.startsWith("LEFT")) 1f else -1f } ?: if (index == 0) 1f else -1f
        val side = PushStride.plantSide(riderForward, riderRight, boardRight, legSide)
        val spot = frame.transform(Vector3f(side * ik.pushPlantSide, 0f, ik.pushPlantAlong)).add(board.getTranslation(Vector3f()))
        val body = go.getComponent<RigidBody3D>()
        val hit = queries.raycast(Vector3f(spot.x, spot.y + ik.deckHeight + ik.probeUp, spot.z), Vector3f(spot.x, spot.y - ik.probeDown, spot.z), body?.collisionMask ?: -1, body)
        if (hit == null) { leg.pushHeld = false; return }
        val fresh = Vector3f(hit.point).add(0f, ankle, 0f)
        if (phase == PushStride.Phase.LIFT) {
            leg.pushHeld = false
            leg.pushGround.set(fresh)
        } else if (!leg.pushHeld) {
            leg.pushGround.set(fresh)
            leg.pushHeld = true
        } else {
            PushStride.hold(leg.pushGround, fresh, ik.pushMaxStride)
        }
        val blend = PushStride.groundBlend(ik.pushCycle, timing)
        target.lerp(Vector3f(leg.pushGround).sub(motion), blend).add(0f, PushStride.stepHeight(ik.pushCycle, timing, ik.pushStepHeight), 0f)
        normal.lerp(hit.normal, blend).normalize()
    }

    /** A leg of a non-humanoid setup counts by its index. */
    private fun isFrontFoot(ik: FootIkComponent, leg: FootIkLeg, index: Int): Boolean {
        val left = leg.resolved?.let { HumanoidBone.fromName(it.endBone) }?.name?.startsWith("LEFT") ?: (index == 0)
        return left == ik.leftFootForward
    }

    /** The floor is the model origin (the animation's ground). */
    private fun probe(ik: FootIkComponent, animator: Animator, skeletonComponent: SkeletonComponent, world: Matrix4f, body: RigidBody3D?, dt: Float) {
        val pose = skeletonComponent.pose
        val skeleton = pose.skeleton
        val locals = animator.ik.sourcePose?.takeIf { it.size == pose.localTransforms.size } ?: pose.localTransforms
        val parents = IkPass.parentsOf(skeleton)
        val floorY = world.m31()
        ik.legStates.forEach { leg ->
            val bone = leg.resolved?.let { skeleton.getBoneByName(it.endBone) }?.index ?: return@forEach
            val foot = world.transformPosition(IkSolvers.globalOf(parents, locals, bone, tmp).getTranslation(Vector3f()))
            val velocity = if (leg.hasPrevFoot && dt > 0f) Vector3f(foot).sub(leg.prevFoot).div(dt) else Vector3f()
            leg.prevFoot.set(foot)
            leg.hasPrevFoot = true
            val ahead = Vector3f()
            // A planted foot of a moving body moves slower than the body.
            val swinging = FootPlacement.landingPoint(foot, velocity, ik.swingLookahead, ik.maxLookahead, FootPlacement.swingThreshold(ik.swingSpeed, ik.speed), ahead)
            FootPlacement.probeSwing(foot, ahead.takeIf { swinging }, floorY, ik.probeUp, ik.probeDown, ik.maxReach, leg) { from, to ->
                queries.raycast(from, to, body?.collisionMask ?: -1, body)
            }
        }
    }
}

/** Degrees: the sole lies flat on the deck whatever the clip does. */
private const val DECK_MAX_ROLL = 120f
