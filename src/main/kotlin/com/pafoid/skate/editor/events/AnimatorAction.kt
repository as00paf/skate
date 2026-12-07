package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.graph.AnimatorMaskDef
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.events.Event

/** Animator inspector edits (EDT-16), turned into undoable commands by AnimatorActionHandler. */
sealed class AnimatorAction(eventName: String) : Event(eventName) {
    /** [path] null removes the controller. */
    data class SetController(val animator: Animator, val path: String?) : AnimatorAction("animator.set_controller")
    data class SetMask(val animator: Animator, val mask: AnimatorMaskDef) : AnimatorAction("animator.set_mask")
    data class SetLod(val animator: Animator, val lod: AnimationLodSettings) : AnimatorAction("animator.set_lod")
    data class SetRootMotion(val animator: Animator, val settings: RootMotionSettings) : AnimatorAction("animator.set_root_motion")
    /** IkSetup inspector "Create target here" on the chain [chainName]. */
    data class CreateIkTarget(val setup: IkSetup, val chainName: String) : AnimatorAction("animator.create_ik_target")
    /** Viewport toolbar: show or hide the IK debug lines. */
    data object ToggleIkDebug : AnimatorAction("animator.toggle_ik_debug")
}
