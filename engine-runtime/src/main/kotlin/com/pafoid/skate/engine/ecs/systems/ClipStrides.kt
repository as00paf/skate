package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.gameplay.LocomotionState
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

    fun clear() {
        worn.clear()
        made.clear()
    }

    fun fit(go: GameObject) {
        val walker = go.getComponent<LocomotionComponent>() ?: return
        val skeleton = go.getComponent<SkeletonComponent>()?.pose?.skeleton ?: return
        go.getComponent<Animator>()?.let { fit(go, walker, it, skeleton) }
    }

    private fun fit(go: GameObject, walker: LocomotionComponent, animator: Animator, skeleton: Skeleton) {
        val mine = worn.getOrPut(walker) { HashMap() }
        val size = go.worldMatrix().getScale(Vector3f()).y
        fun wanted(speed: Float) = if (walker.fitStride && size > 0f) speed / size else 0f
        val speeds = listOf(LocomotionState.WALK to walker.walkSpeed, LocomotionState.RUN to walker.runSpeed)
        for ((state, speed) in speeds) {
            val shown = walker.animations[state.name]?.let(animator::clipFor) ?: continue
            val fit = refitted(shown, mine[state]?.takeIf { it.by === shown }, skeleton, wanted(speed))
            if (fit.by !== shown) animator.replaceClip(shown, fit.by)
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
