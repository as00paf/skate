package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.events.Event
import java.io.File

data class OpenAnimatorController(val path: String?, val animator: Animator? = null) : Event("animator.open_controller")

data class AnimatorControllerSaved(val path: String, val file: File) : Event("animator.controller_saved")
