package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.gameplay.LocomotionState
import com.pafoid.skate.engine.gameplay.gait.LeadingFoot
import com.pafoid.skate.engine.gameplay.gait.StepIn
import com.pafoid.skate.engine.gameplay.gait.StrideFit
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix4f
import org.joml.Vector3f
import java.util.WeakHashMap
import kotlin.math.abs

/** Gives each character walk and run clips that fit its speeds. Characters of one rig share them. */
internal class ClipStrides {
    /** [by] is [clip] itself when it cannot be fitted. */
    private class Fitted(val clip: Animation, val by: Animation, val speed: Float)

    private data class Key(val clip: Animation, val rig: List<Matrix4f>, val speed: Float)

    private val worn = WeakHashMap<LocomotionComponent, MutableMap<LocomotionState, Fitted>>()
    private val made = HashMap<Key, Animation>()
    private val entries = HashMap<Pair<Animation, List<Matrix4f>>, StepIn?>()

    fun clear() {
        worn.clear()
        made.clear()
        entries.clear()
    }

    fun fit(go: GameObject) {
        val walker = go.getComponent<LocomotionComponent>() ?: return
        val skeleton = go.getComponent<SkeletonComponent>()?.pose?.skeleton ?: return
        go.getComponent<Animator>()?.let { fit(go, walker, it, skeleton) }
    }

    /** Starts the walk or run [animator] was just given at the step that carries on what the legs were doing. */
    fun stepIn(go: GameObject, animator: Animator) {
        val clip = stepsOf(go, animator) ?: return
        val movement = animator.movement ?: return
        val entry = go.getComponent<SkeletonComponent>()?.let { entryOf(clip, it.pose.skeleton) }
        entry?.let {
            animator.currentTime = it.timeFor(movement, animator.playbackSpeed, animator.blendDuration)
        }
    }

    /** Mirrors the clip [animator] was just given when that takes the feet less far. */
    fun lead(go: GameObject, animator: Animator) {
        val clip = animator.currentAnimation?.takeIf { animator.stateMachine == null } ?: return
        val skeleton = go.getComponent<SkeletonComponent>()?.pose?.skeleton
        val movement = animator.movement
        if (skeleton == null || movement == null) return
        val start = animator.clipTime.takeUnless { it.isNaN() } ?: animator.currentTime
        animator.keepKnees(skeleton)
        val met = start + animator.blendDuration * animator.playbackSpeed
        animator.mirrored = LeadingFoot.mirrored(clip, met, movement.shown, skeleton)
    }

    /** The clip [animator] plays when it is the character's walk or run. */
    private fun stepsOf(go: GameObject, animator: Animator): Animation? {
        val walker = go.getComponent<LocomotionComponent>()?.takeIf { animator.stateMachine == null }
        return listOf(LocomotionState.WALK, LocomotionState.RUN)
            .mapNotNull { state -> walker?.animations?.get(state.name)?.let(animator::clipFor) }
            .find { it === animator.currentAnimation }
    }

    /** Takes tens of milliseconds the first time: [fit] asks for it before he moves. */
    private fun entryOf(clip: Animation, skeleton: Skeleton): StepIn? =
        entries.getOrPut(clip to skeleton.getAllBones().map { it.bindLocalTransform }) { StepIn.of(clip, skeleton) }

    private fun fit(go: GameObject, walker: LocomotionComponent, animator: Animator, skeleton: Skeleton) {
        val mine = worn.getOrPut(walker) { HashMap() }
        val size = go.worldMatrix().getScale(Vector3f()).y
        fun wanted(speed: Float) = if (walker.fitStride && size > 0f) speed / size else 0f
        val speeds = listOf(LocomotionState.WALK to walker.walkSpeed, LocomotionState.RUN to walker.runSpeed)
        for ((state, speed) in speeds) {
            val shown = walker.animations[state.name]?.let(animator::clipFor) ?: continue
            val last = mine[state]?.takeIf { it.by === shown }
            val fit = refitted(shown, last, skeleton, wanted(speed))
            if (fit.by !== shown) animator.replaceClip(shown, fit.by)
            if (fit !== last && animator.stateMachine == null) entryOf(fit.by, skeleton)
            mine[state] = fit
        }
    }

    private fun refitted(shown: Animation, last: Fitted?, skeleton: Skeleton, wanted: Float): Fitted {
        if (last != null && abs(wanted - last.speed) <= last.speed * CLOSE) return last
        val clip = last?.clip ?: shown
        return Fitted(clip, if (wanted > 0f) fitted(clip, skeleton, wanted) else clip, wanted)
    }

    private fun fitted(clip: Animation, skeleton: Skeleton, speed: Float): Animation {
        val rig = skeleton.getAllBones().map { it.bindLocalTransform }
        return made.getOrPut(Key(clip, rig, speed)) { StrideFit.of(clip, skeleton, speed)?.clip ?: clip }
    }

    private companion object {
        /** A change of speed the playback rate alone makes up for. */
        const val CLOSE = 0.03f
    }
}
