package com.pafoid.skate.editor.automation

import org.lwjgl.glfw.GLFW

/** Key chords of UI scripts (`"ctrl+s"`, `"enter"`, `"shift+tab"`), as GLFW key codes and modifier bits. */
object UiKeys {
    /** [key] pressed with the [modifiers] (GLFW key codes, held first and let go last); [mods] is GLFW's bit mask. */
    data class Chord(val text: String, val key: Int, val modifiers: List<Int>, val mods: Int)

    /** Modifier keys held during a click (`"ctrl"`, `"ctrl+shift"`): GLFW key codes and the bit mask. */
    data class Modifiers(val text: String, val keys: List<Int>, val mods: Int) {
        companion object {
            val NONE = Modifiers("", emptyList(), 0)
        }
    }

    private val MODIFIERS = mapOf(
        "ctrl" to (GLFW.GLFW_KEY_LEFT_CONTROL to GLFW.GLFW_MOD_CONTROL),
        "shift" to (GLFW.GLFW_KEY_LEFT_SHIFT to GLFW.GLFW_MOD_SHIFT),
        "alt" to (GLFW.GLFW_KEY_LEFT_ALT to GLFW.GLFW_MOD_ALT),
    )

    private val NAMED = mapOf(
        "enter" to GLFW.GLFW_KEY_ENTER, "escape" to GLFW.GLFW_KEY_ESCAPE, "tab" to GLFW.GLFW_KEY_TAB,
        "space" to GLFW.GLFW_KEY_SPACE, "backspace" to GLFW.GLFW_KEY_BACKSPACE,
        "delete" to GLFW.GLFW_KEY_DELETE, "up" to GLFW.GLFW_KEY_UP, "down" to GLFW.GLFW_KEY_DOWN,
        "left" to GLFW.GLFW_KEY_LEFT, "right" to GLFW.GLFW_KEY_RIGHT, "home" to GLFW.GLFW_KEY_HOME,
        "end" to GLFW.GLFW_KEY_END,
    )

    fun parse(text: String): Chord {
        val parts = text.lowercase().split('+').map { it.trim() }
        require(parts.none { it.isEmpty() }) { "'keys' has an empty part: '$text'" }
        val mods = parts.dropLast(1).map {
            MODIFIERS[it] ?: throw IllegalArgumentException("unknown modifier '$it' in '$text' (ctrl, shift, alt)")
        }
        val known = "a-z, 0-9, f1-f12, ${NAMED.keys.joinToString()}"
        val name = parts.last()
        val key = key(name) ?: throw IllegalArgumentException("unknown key '$name' in '$text' ($known)")
        return Chord(text, key, mods.map { it.first }, mods.fold(0) { acc, m -> acc or m.second })
    }

    fun parseModifiers(text: String): Modifiers {
        val parts = text.lowercase().split('+').map { it.trim() }
        val found = parts.map {
            MODIFIERS[it] ?: throw IllegalArgumentException("unknown modifier '$it' in '$text' (ctrl, shift, alt)")
        }
        return Modifiers(text, found.map { it.first }, found.fold(0) { acc, m -> acc or m.second })
    }

    private fun key(name: String): Int? {
        val c = name.singleOrNull()
        val function = name.removePrefix("f").toIntOrNull()?.takeIf { name.startsWith("f") && it in 1..12 }
        return when {
            name in NAMED -> NAMED.getValue(name)
            c != null && c in 'a'..'z' -> GLFW.GLFW_KEY_A + (c - 'a')
            c != null && c in '0'..'9' -> GLFW.GLFW_KEY_0 + (c - '0')
            function != null -> GLFW.GLFW_KEY_F1 + function - 1
            else -> null
        }
    }
}
