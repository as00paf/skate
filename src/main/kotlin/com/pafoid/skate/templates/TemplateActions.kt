package com.pafoid.skate.templates

import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ProjectAction

/** A template's button action: any of [keys] on the keyboard, any of [buttons] (`GamepadConstants`) on a gamepad. */
fun buttonAction(id: String, name: String, category: String, keys: List<Int>, buttons: List<Int>) = ProjectAction(
    id = id, name = name, category = category,
    defaults = keys.map { ActionBinding.Key(it) } + buttons.map { ActionBinding.GamepadButton(it) },
)
