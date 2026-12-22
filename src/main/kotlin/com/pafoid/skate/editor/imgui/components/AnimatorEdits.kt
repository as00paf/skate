package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.operations.AnimationOps
import com.pafoid.skate.editor.operations.Ref
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.graph.AnimatorMaskDef
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkSetup

/**
 * The Animator and IK Setup inspectors' edits: each runs its animation operation on the editor's session, one undo
 * step.
 */
object AnimatorEdits {
    /** [path] null removes the controller. */
    fun setController(animator: Animator, path: String?) =
        EditorViews.run(AnimationOps.setController, AnimationOps.SetController(Ref.live(animator), path))

    fun setMask(animator: Animator, mask: AnimatorMaskDef) =
        EditorViews.run(AnimationOps.setMask, AnimationOps.AnimatorValue(Ref.live(animator), mask))

    fun setRootMotion(animator: Animator, settings: RootMotionSettings) =
        EditorViews.run(AnimationOps.setRootMotion, AnimationOps.AnimatorValue(Ref.live(animator), settings))

    fun setLod(animator: Animator, lod: AnimationLodSettings) =
        EditorViews.run(AnimationOps.setLod, AnimationOps.AnimatorValue(Ref.live(animator), lod))

    fun createIkTarget(setup: IkSetup, chainName: String) =
        EditorViews.run(AnimationOps.createIkTarget, AnimationOps.IkTarget(Ref.live(setup), chainName))
}
