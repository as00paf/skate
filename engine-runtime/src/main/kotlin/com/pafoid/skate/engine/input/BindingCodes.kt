package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.input.listeners.GamepadConstants

private const val UNKNOWN = "unknown"
private const val POSITIVE = ".pos"
private const val NEGATIVE = ".neg"
private const val MOUSE_BUTTONS = 8

internal val KEY_CODES = 32..348

/**
 * Text form of an [ActionBinding]'s source, for scripts: the string-table key of its name ([BindingNames]) without
 * the prefix, such as `key.space`, `key.f`, `mouse.left`, `pad.a`, `axis.lt` or `axis.left_y.neg`. A source without a
 * name uses its number (`key.161`, `axis.7.pos`). The scale is not part of it, except the direction of an axis.
 */
object BindingCodes {
    private val named: Map<String, ActionBinding> = buildMap {
        val axes = GamepadConstants.AXIS_LEFT_X..GamepadConstants.AXIS_RIGHT_TRIGGER
        val sources = KEY_CODES.map { ActionBinding.Key(it) } +
            (0 until MOUSE_BUTTONS).map { ActionBinding.MouseButton(it) } +
            (0 until GamepadConstants.BUTTON_COUNT).map { ActionBinding.GamepadButton(it) } +
            axes.flatMap { listOf(ActionBinding.GamepadAxis(it), ActionBinding.GamepadAxis(it, -1f)) }
        sources.forEach { putIfAbsent(of(it), it) }
    }

    fun of(binding: ActionBinding): String {
        val key = BindingNames.of(binding, directional = true).key.removePrefix(BindingNames.PREFIX)
        if (!key.endsWith(UNKNOWN)) return key
        val kind = key.removeSuffix(UNKNOWN)
        return when (binding) {
            is ActionBinding.Key -> "$kind${binding.key}"
            is ActionBinding.MouseButton -> "$kind${binding.button}"
            is ActionBinding.GamepadButton -> "$kind${binding.button}"
            is ActionBinding.GamepadAxis -> "$kind${binding.axis}${if (binding.scale < 0f) NEGATIVE else POSITIVE}"
        }
    }

    /** The binding [code] names, with scale 1 (-1 for the negative direction of an axis), or null. */
    fun parse(code: String): ActionBinding? {
        val text = code.trim().lowercase()
        named[text]?.let { return it }
        val scale = if (text.endsWith(NEGATIVE)) -1f else 1f
        val source = text.removeSuffix(NEGATIVE).removeSuffix(POSITIVE)
        val number = source.substringAfter('.').toIntOrNull()?.takeIf { it >= 0 }
        return when (source.substringBefore('.')) {
            "key" -> number?.takeIf { it in KEY_CODES }?.let { ActionBinding.Key(it) }
            "mouse" -> number?.let { ActionBinding.MouseButton(it) }
            "pad" -> number?.let { ActionBinding.GamepadButton(it) }
            "axis" -> (named["$source$POSITIVE"] as? ActionBinding.GamepadAxis)?.copy(scale = scale)
                ?: number?.let { ActionBinding.GamepadAxis(it, scale) }
            else -> null
        }
    }
}
