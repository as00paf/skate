package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.BindingCodes
import com.pafoid.skate.engine.input.BindingNames
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

object BindingNumbers {
    private val fields = mapOf("key" to "key", "mouse" to "button", "pad" to "button", "axis" to "axis")

    private val padButtons = (0 until GamepadConstants.BUTTON_COUNT)
        .joinToString { "${BindingCodes.of(ActionBinding.GamepadButton(it)).removePrefix("pad.")} $it" }

    private val axes = (GamepadConstants.AXIS_LEFT_X..GamepadConstants.AXIS_RIGHT_TRIGGER)
        .joinToString { "${BindingNames.of(ActionBinding.GamepadAxis(it)).key.removePrefix("binding.axis.")} $it" }

    val DOC = "A binding takes a name or a number: {\"type\":\"pad\",\"button\":\"dpad_up\"}. " +
        "Gamepad buttons (pad): $padButtons. Axes (axis): $axes. " +
        "Mouse buttons (mouse): left, right, middle. " +
        "Keys (key): space, a, 1, left_shift, up, f1, kp_0 or a GLFW key code"

    fun resolve(json: JsonElement): JsonElement = when (json) {
        is JsonArray -> JsonArray(json.map(::resolve))
        is JsonObject -> JsonObject(json.mapValues { (_, value) -> resolve(value) } + named(json))
        else -> json
    }

    private fun named(json: JsonObject): Map<String, JsonElement> {
        val type = (json["type"] as? JsonPrimitive)?.contentOrNull
        val field = type?.let(fields::get)
        val name = (json[field.orEmpty()] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return if (field == null || name == null) emptyMap() else mapOf(field to JsonPrimitive(number(type, name)))
    }

    private fun number(type: String, name: String): Int =
        when (val source = BindingCodes.parse("$type.$name").takeUnless { '.' in name }) {
            is ActionBinding.Key -> source.key
            is ActionBinding.MouseButton -> source.button
            is ActionBinding.GamepadButton -> source.button
            is ActionBinding.GamepadAxis -> source.axis
            null -> throw OpFailure("No '$type' binding is named '$name'. $DOC")
        }
}
