package com.pafoid.skate.editor.animation

import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkeletonComponent

/** What the Animator inspector's clip list, Play, Stop, Reset and timeline do, by mode: */
object AnimatorControls {

    fun isPlaying(animator: Animator, running: Boolean): Boolean = when {
        !running -> animator.editPreview
        animator.stateMachine != null -> !animator.controllerPaused
        else -> animator.isPlaying
    }

    fun togglePlay(animator: Animator, running: Boolean) {
        when {
            !running -> animator.editPreview = !animator.editPreview
            animator.stateMachine != null -> animator.controllerPaused = !animator.controllerPaused
            else -> animator.isPlaying = !animator.isPlaying
        }
    }

    fun selectClip(animator: Animator, clip: Animation, skeleton: SkeletonComponent?, running: Boolean) {
        if (animator.stateMachine != null) {
            animator.inspectorClip = clip
            animator.inspectorTime = 0f
            if (running) animator.controllerPaused = false
        } else {
            animator.play(clip, 0f)
            animator.currentTime = 0f
        }
        if (!running) animator.editPreview = true
        skeleton?.let(animator::applyPose)
    }

    fun overridesController(animator: Animator): Boolean = animator.inspectorClip != null

    fun stop(animator: Animator, skeleton: SkeletonComponent?) {
        animator.inspectorClip = null
        animator.inspectorTime = 0f
        skeleton?.let(animator::applyPose)
    }

    fun reset(animator: Animator, skeleton: SkeletonComponent?) {
        animator.inspectorClip = null
        animator.inspectorTime = 0f
        animator.stateMachine?.reset()
        animator.currentTime = 0f
        animator.blendTime = 0f
        animator.previousAnimation = null
        skeleton?.let(animator::applyPose)
    }

    fun timelineClip(animator: Animator): Animation? = when {
        animator.inspectorClip != null -> animator.inspectorClip
        animator.stateMachine == null -> animator.currentAnimation
        else -> null
    }

    fun timelineTime(animator: Animator): Float = if (animator.inspectorClip != null) animator.inspectorTime else animator.currentTime

    fun scrub(animator: Animator, skeleton: SkeletonComponent?, time: Float, running: Boolean) {
        if (animator.inspectorClip != null) {
            animator.inspectorTime = time
            if (running) animator.controllerPaused = true
        } else {
            animator.currentTime = time
            if (running) animator.isPlaying = false
        }
        if (!running) animator.editPreview = false
        skeleton?.let(animator::applyPose)
    }

    fun showsClipTimeline(animator: Animator): Boolean = timelineClip(animator) != null
}
