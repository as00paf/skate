package com.pafoid.skate.engine.input

import kotlinx.serialization.Serializable

@Serializable
data class InputBinding(
    var keyboardKey: Int = -1,
    var gamepadButton: Int = -1,
    var gamepadAxis: Int = -1,
    var inverted: Boolean = false
)
