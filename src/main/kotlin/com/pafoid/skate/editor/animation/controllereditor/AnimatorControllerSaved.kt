package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.engine.events.Event
import java.io.File

data class AnimatorControllerSaved(val path: String, val file: File) : Event("animator.controller_saved")
