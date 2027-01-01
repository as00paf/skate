package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.graph.MountPose
import com.pafoid.skate.engine.animation.ik.TwoBoneIkConstraint
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.gameplay.ik.DeckFeet
import com.pafoid.skate.engine.gameplay.ik.FootIkBinder
import com.pafoid.skate.engine.gameplay.ik.FootIkLeg
import com.pafoid.skate.engine.gameplay.ik.FootPlacement
import com.pafoid.skate.engine.gameplay.ik.PushStride
import com.pafoid.skate.engine.gameplay.ik.StrideFrame
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/** Holds a rider's feet on the deck of its mount, and steps the pushing foot to the ground beside it. */
internal class DeckLock(private val queries: GroundQueries, private val scene: () -> GameObject) {
    private val boardFrame = Quaternionf()
    private val worldToModel = Matrix4f()
    private val clipMount = MountPose()
    private val strides = PushStrides()

    /**
     * Deck goals are absolute, so the clip's own foot motion cannot lift a foot off the board. They go to the
     * constraints in model space, which keeps them on the board when the next frame's animation solves them first.
     * A clip that moves the board places the feet on it too, and keeps them: they only lean with it. False when the
     * feet are not on a board.
     */
    fun lock(go: GameObject, ik: FootIkComponent, binder: FootIkBinder, world: Matrix4f, dt: Float): Boolean {
        val deck = deckPose(go, ik, world)
        ik.pushCycle = if (deck != null && ik.pushStep) pushCycle(ik, go.getComponent<Animator>()) else -1f
        ik.pushStepPhase = PushStride.phase(ik.pushCycle, ik.pushTiming)
        worldToModel.set(world).invert()
        val animator = go.getComponent<Animator>()
        val byClip = animator?.mountPose(clipMount) ?: 0f
        val clipFeet = if (deck != null && byClip > 0f) clipFeet(go, animator, world) else null
        strides.update(go, clipFeet, ik.legStates, StrideFrame(world, clipFeet?.up ?: Vector3f(WORLD_UP), dt))
        var drop = 0f
        ik.legStates.forEachIndexed { i, leg ->
            val constraint = binder.deck.getOrNull(i) ?: return@forEachIndexed
            val gameplay = if (isFrontFoot(go, ik, leg, i)) ik.frontFootDeckWeight else ik.backFootDeckWeight
            val goal = if (deck != null) ik.deckLockWeight.coerceIn(0f, 1f) * gameplay.coerceIn(0f, 1f) else 0f
            leg.deckWeight = FootPlacement.weightStep(leg.deckWeight, goal, dt, ik.rampSeconds)
            if (deck != null) placeOnDeck(deck, ik, i, constraint) else leg.pushHeld = false
            constraint.weight = leg.deckWeight * (1f - byClip)
            constraint.endRotation = null
            clipFeet?.goal(leg)?.let { goal ->
                val weight = byClip * ik.deckLockWeight.coerceIn(0f, 1f)
                lean(constraint, goal, weight)
                val spot = worldToModel.transformPosition(Vector3f(leg.deckGoal))
                clipFeet.liftOut(leg, goal, constraint.target, spot, byClip)
                drop = maxOf(drop, goal.hipDrop * weight)
            }
        }
        ik.deckHipDrop = maxOf(drop, ik.deckHipDrop - HIP_RISE * dt)
        drop = ik.deckHipDrop
        binder.deckPelvis?.let { it.offset.set(0f, -drop, 0f); it.weight = if (drop > 0f) 1f else 0f }
        return deck != null
    }

    private fun clipFeet(go: GameObject, animator: Animator?, world: Matrix4f): ClipFeet? {
        val rider = go.getComponent<MountRiderComponent>()
        val skeleton = go.getComponent<SkeletonComponent>()
        if (rider == null || skeleton == null || animator == null) return null
        return ClipFeet(Matrix4f(worldToModel).mul(rider.lean).mul(world), animator, skeleton)
    }

    private class DeckPose(
        val rider: GameObject,
        val mount: GameObject,
        val board: Matrix4f,
        val frame: Quaternionf,
        val world: Matrix4f,
    ) {
        val scale = world.getScale(Vector3f()).y
    }

    private fun deckPose(go: GameObject, ik: FootIkComponent, world: Matrix4f): DeckPose? {
        val rider = go.getComponent<MountRiderComponent>()
            ?.takeIf { it.enabled && it.mounted && ik.deckLock && !it.flight.feetOff }
        val mount = rider?.let { findMountObject(scene(), it.mountTargetName, go) }
        val board = mount?.getComponent<Transform>()?.worldMatrix ?: return null
        val frame = DeckFeet.frame(board, rider.mountSpin, ik.deckFollowSpin, boardFrame)
        return DeckPose(go, mount, board, frame, world)
    }

    private fun placeOnDeck(deck: DeckPose, ik: FootIkComponent, index: Int, constraint: TwoBoneIkConstraint) {
        val leg = ik.legStates[index]
        val front = isFrontFoot(deck.rider, ik, leg, index)
        val pushing = front == ik.pushWithFrontFoot
        leg.deckGoal.set(deckGoal(deck.mount, deck.frame, front, ik, leg.ankleHeight * deck.scale))
        if (!pushing && ik.pushWithFrontFoot && ik.pushCycle >= 0f) {
            leg.deckGoal.lerp(frontSpot(deck, ik), PushStride.groundBlend(ik.pushCycle, ik.pushTiming))
        }
        val flick = if (front) ik.frontFootFlick * toeSide(deck, ik) else 0f
        DeckFeet.lift(deck.frame, ik.deckLift, flick, leg.deckGoal)
        val normal = deck.frame.transform(Vector3f(WORLD_UP))
        constraint.target.set(leg.deckGoal)
        constraint.endNormal = normal
        constraint.endNormalWeight = ik.footRoll.coerceIn(0f, 1f)
        constraint.maxRollDegrees = DECK_MAX_ROLL
        if (pushing) pushStep(deck, ik, index, constraint.target, normal)
        worldToModel.transformPosition(constraint.target)
        worldToModel.transformDirection(normal).normalize()
    }

    /** Where the front foot leaves the deck to push, and the back foot slides up to. */
    private fun frontSpot(deck: DeckPose, ik: FootIkComponent): Vector3f {
        val foot = ik.legStates.filterIndexed { i, leg -> isFrontFoot(deck.rider, ik, leg, i) }.firstOrNull()
        val ankle = foot?.ankleHeight ?: 0f
        return deckGoal(deck.mount, deck.frame, front = true, ik, ankle * deck.scale)
    }

    private fun toeSide(deck: DeckPose, ik: FootIkComponent): Float {
        val riderForward = deck.world.transformDirection(Vector3f(0f, 0f, 1f)).normalize()
        val boardRight = deck.frame.transform(Vector3f(1f, 0f, 0f))
        return DeckFeet.toeSide(riderForward, boardRight, leftFootForward(deck.rider, ik))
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

    /** With no ground under the spot (over a gap) the foot stays on the deck. */
    private fun pushStep(deck: DeckPose, ik: FootIkComponent, index: Int, target: Vector3f, normal: Vector3f) {
        val leg = ik.legStates[index]
        val frame = deck.frame
        val world = deck.world
        val timing = ik.pushTiming
        val phase = ik.pushStepPhase
        if (phase == PushStride.Phase.DECK) { leg.pushHeld = false; return }
        val boardRight = frame.transform(Vector3f(1f, 0f, 0f))
        val riderForward = world.transformDirection(Vector3f(0f, 0f, 1f)).normalize()
        val riderRight = world.transformDirection(Vector3f(1f, 0f, 0f)).normalize()
        val legSide = if (isLeft(leg, index)) 1f else -1f
        val side = PushStride.plantSide(riderForward, riderRight, boardRight, legSide)
        val spot = frame.transform(Vector3f(side * ik.pushPlantSide, 0f, ik.pushPlantAlong))
            .add(deck.board.getTranslation(Vector3f()))
        val body = deck.rider.getComponent<RigidBody3D>()
        val top = Vector3f(spot).add(0f, ik.deckHeight + ik.probeUp, 0f)
        val hit = queries.raycast(top, Vector3f(spot).sub(0f, ik.probeDown, 0f), body?.collisionMask ?: -1, body)
        if (hit == null) { leg.pushHeld = false; return }
        val fresh = Vector3f(hit.point).add(0f, leg.ankleHeight * deck.scale, 0f)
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
        target.lerp(leg.pushGround, blend).add(0f, PushStride.stepHeight(ik.pushCycle, timing, ik.pushStepHeight), 0f)
        normal.lerp(hit.normal, blend).normalize()
    }

    private fun isFrontFoot(go: GameObject, ik: FootIkComponent, leg: FootIkLeg, index: Int): Boolean =
        isLeft(leg, index) == leftFootForward(go, ik)

    /** A mirrored clip swaps the feet, and one that goes the other way swaps them back. */
    private fun leftFootForward(go: GameObject, ik: FootIkComponent): Boolean {
        val machine = go.getComponent<Animator>()?.stateMachine ?: return ik.leftFootForward
        return ik.leftFootForward != (machine.mirrored != machine.turned)
    }
}

/** The clip's goal joins the deck's, each by its share of the pose. */
private fun lean(constraint: TwoBoneIkConstraint, goal: ClipFeet.Goal, weight: Float) {
    val total = constraint.weight + weight
    if (total <= 0f) return
    val share = weight / total
    constraint.target.lerp(goal.ankle, share)
    constraint.endRotation = goal.turn
    constraint.endRotationWeight = share
    constraint.endNormalWeight *= 1f - share
    constraint.weight = total
}

private fun socketPosition(mount: GameObject, name: String): Vector3f? {
    fun find(go: GameObject): GameObject? =
        go.children.firstNotNullOfOrNull { child -> child.takeIf { it.name == name } ?: find(child) }
    return find(mount)?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f())
}

/** -1 when not pushing. The animator's cycle is shifted so it starts when the clip's foot leaves the deck. */
private fun pushCycle(ik: FootIkComponent, animator: Animator?): Float {
    if (ik.pushPhase >= 0f) return ik.pushPhase
    val machine = animator?.stateMachine
    val clip = animator?.currentAnimation?.name
    val clipCycle = when {
        machine != null ->
            PushStride.cycle(machine.currentState, machine.normalizedTime, ik.pushState, ik.pushPhase)
        clip != null && ik.pushState.isNotEmpty() && clip.contains(ik.pushState, ignoreCase = true) ->
            PushStride.cycle(ik.pushState, animator.normalizedTime, ik.pushState, ik.pushPhase)
        else -> -1f
    }
    return PushStride.shift(clipCycle, ik.pushStart)
}

/** A leg of a non-humanoid setup counts by its index. */
private fun isLeft(leg: FootIkLeg, index: Int): Boolean =
    leg.isLeft() ?: (index == 0)

/** m/s back up; down they go at once, or the foot would not reach. */
private const val HIP_RISE = 1.2f

/** Degrees: the sole lies flat on the deck whatever the clip does. */
private const val DECK_MAX_ROLL = 120f
