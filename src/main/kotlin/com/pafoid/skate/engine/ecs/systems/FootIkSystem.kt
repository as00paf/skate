package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.animation.ik.IkDebugSink
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.gameplay.ground.GroundQueries
import com.pafoid.skate.engine.gameplay.ik.FootIkBinder
import com.pafoid.skate.engine.gameplay.ik.FootIkDebugDraw
import com.pafoid.skate.engine.gameplay.ik.FootPlacement
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix4f
import org.joml.Vector3f
import java.util.IdentityHashMap
import kotlin.math.sqrt
import kotlin.reflect.KClass

/**
 * Foot IK (GPL-40 §2.2 step 9, GPL-40g = ANI-34). After the animation of the frame, for every character with a
 * [FootIkComponent]: reads the animated (pre-IK) foot positions, probes the ground under each, and sets the leg
 * constraints and the pelvis offset on its [Animator]'s IK rig, which [AnimationSystem] solves on the next frame. The
 * targets are offsets added to the animated feet, so a walk cycle keeps its stride.
 *
 * The weight is the component's weight, faded out above `activeBelowSpeed` (the targets hold still meanwhile) and
 * ramped to 0 when the component is off, the character is airborne or rides a mount.
 */
class FootIkSystem(private val queries: GroundQueries) : System(priority = ExecutionPriority.DEFAULT) {
    override val phase = SystemPhase.LATE_UPDATE
    override val runsAfter: List<KClass<out System>> get() = listOf(TransformSystem::class)

    /** Receives the debug view's lines (world space) for components with `debugDraw` on; wired by the engine. */
    var debugSink: IkDebugSink? = null

    private val characters = query(FootIkComponent::class, Animator::class, SkeletonComponent::class, topLevelOnly = true)
    private val binders = IdentityHashMap<FootIkComponent, Pair<FootIkBinder, Animator>>()
    private val tmp = Matrix4f()

    private companion object {
        val UP = Vector3f(0f, 1f, 0f)
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        val seen = java.util.Collections.newSetFromMap(IdentityHashMap<FootIkComponent, Boolean>())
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
        // A removed component (or character) takes its constraints with it.
        binders.entries.removeIf { (ik, entry) -> (ik !in seen).also { gone -> if (gone) entry.first.detach(entry.second.ik) } }
    }

    private fun step(go: GameObject, ik: FootIkComponent, binder: FootIkBinder, animator: Animator, skeletonComponent: SkeletonComponent, world: Matrix4f, dt: Float) {
        val body = go.getComponent<RigidBody3D>()
        ik.speed = body?.linearVelocity?.let { sqrt(it.x * it.x + it.z * it.z) } ?: 0f
        val grounded = go.getComponent<GroundStateComponent>()?.ground?.standing ?: true
        val mounted = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.mounted == true
        val on = ik.enabled && (!ik.onlyGrounded || grounded) && !(ik.notWhileMounted && mounted)
        ik.appliedWeight = if (on) ik.weight.coerceIn(0f, 1f) * FootPlacement.speedFactor(ik.speed, ik.activeBelowSpeed, ik.speedFade) else 0f
        ik.frozen = ik.speed > ik.activeBelowSpeed

        if (on && !ik.frozen) probe(ik, animator, skeletonComponent, world, body)

        var pelvisWeight = 0f
        ik.legStates.forEachIndexed { i, leg ->
            val constraint = binder.legs.getOrNull(i) ?: return@forEachIndexed
            if (!ik.frozen) leg.offset = FootPlacement.smooth(leg.offset, if (leg.valid) leg.targetOffset else 0f, dt, ik.smoothing)
            leg.weight = FootPlacement.weightStep(leg.weight, if (leg.valid) ik.appliedWeight else 0f, dt, ik.rampSeconds)
            constraint.target.set(0f, leg.offset, 0f)
            if (!ik.frozen) FootPlacement.smoothNormal(leg.normal, if (leg.valid) leg.targetNormal else UP, dt, ik.smoothing)
            constraint.endNormal = leg.normal
            constraint.endNormalWeight = ik.footRoll.coerceIn(0f, 1f)
            constraint.maxRollDegrees = ik.maxRollDegrees
            constraint.weight = leg.weight
            pelvisWeight = maxOf(pelvisWeight, leg.weight)
        }
        if (!ik.frozen) {
            val drop = FootPlacement.hipDrop(ik.legStates.filter { it.valid && it.resolved != null }.map { it.offset }, ik.hipDrop)
            ik.pelvisOffset = FootPlacement.smooth(ik.pelvisOffset, drop, dt, ik.smoothing)
        }
        binder.pelvis?.let { it.offset.set(0f, ik.pelvisOffset, 0f); it.weight = pelvisWeight }
    }

    /** Probes the ground under each animated foot; the floor is the model origin (the animation's ground). */
    private fun probe(ik: FootIkComponent, animator: Animator, skeletonComponent: SkeletonComponent, world: Matrix4f, body: RigidBody3D?) {
        val pose = skeletonComponent.pose
        val skeleton = pose.skeleton
        val locals = animator.ik.sourcePose?.takeIf { it.size == pose.localTransforms.size } ?: pose.localTransforms
        val parents = IkPass.parentsOf(skeleton)
        val floorY = world.m31()
        ik.legStates.forEach { leg ->
            val bone = leg.resolved?.let { skeleton.getBoneByName(it.endBone) }?.index ?: return@forEach
            val foot = world.transformPosition(IkSolvers.globalOf(parents, locals, bone, tmp).getTranslation(Vector3f()))
            FootPlacement.probe(foot, floorY, ik.probeUp, ik.probeDown, ik.maxReach, leg) { from, to ->
                queries.raycast(from, to, body?.collisionMask ?: -1, body)
            }
        }
    }
}
