package com.pafoid.skate.editor.animation.controllereditor

/** Where a clip-picker entry comes from. */
enum class ClipSource { CHARACTER, CONTROLLER, PROJECT, POSE }

data class ClipOption(val name: String, val source: ClipSource, val path: String? = null)
