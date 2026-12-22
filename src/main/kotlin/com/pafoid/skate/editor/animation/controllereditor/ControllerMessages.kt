package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.engine.animation.graph.ControllerProblem
import com.pafoid.skate.engine.animation.graph.ParameterUsage
import com.pafoid.skate.engine.core.StringManager

val ControllerProblem.messageKey: String get() = "lbl.animator_window.error.${name.lowercase()}"

fun AnimatorWindowController.messageText(strings: StringManager): String? {
    val key = message ?: return null
    return if (strings.hasString(key)) strings.format(key, messageArgs.map { argText(it, strings) }) else key
}

private fun argText(arg: Any, strings: StringManager): Any = when (arg) {
    is List<*> -> arg.filterNotNull().joinToString { argText(it, strings).toString() }
    is ParameterUsage.Transition ->
        arg.copy(from = arg.from ?: strings.getString("lbl.animator_window.any_state")).toString()
    is ParameterUsage.Tilt -> strings.getString("lbl.animator_window.tilt_usage", arg.bone)
    else -> arg
}
