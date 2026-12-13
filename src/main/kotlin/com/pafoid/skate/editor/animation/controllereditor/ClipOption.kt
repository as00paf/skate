package com.pafoid.skate.editor.animation.controllereditor

enum class ClipSource { CHARACTER, CONTROLLER, PROJECT, POSE }

data class ClipOption(val name: String, val source: ClipSource, val path: String? = null)
