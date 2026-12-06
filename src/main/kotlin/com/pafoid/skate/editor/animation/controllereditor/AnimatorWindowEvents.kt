package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.events.Event
import java.io.File

/**
 * Opens a controller in the Animator window and shows it (Animator inspector Edit button, Project window). With an
 * [animator], it becomes the window's preview character and [path] defaults to its controller.
 */
data class OpenAnimatorController(val path: String?, val animator: Animator? = null) : Event("animator.open_controller")

/** A controller file was saved from the Animator window: Animators using it are rebuilt (ANI-21 §5.4, Q5). */
data class AnimatorControllerSaved(val path: String, val file: File) : Event("animator.controller_saved")
