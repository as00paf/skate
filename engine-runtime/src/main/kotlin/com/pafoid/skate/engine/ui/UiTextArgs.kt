package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.StringManager

/**
 * Resolves runtime UI text (text, button labels, list rows) from a string key and its args.
 *
 * An arg is a plain value (`"42"`, a player name) unless it starts with [KEY_PREFIX]: `@items.sword` is the text of the
 * key `items.sword` in the current locale, so `hud.picked=Picked up %s` with `@items.sword` reads "Picked up Sword" in
 * English and "Ramassé : Épée" in French. `@@` starts a plain value that begins with `@` (`@@bob` shows `@bob`).
 */
object UiTextArgs {
    const val KEY_PREFIX = "@"

    /** The arg as shown: a plain value as is, an `@key` arg looked up in [strings]. */
    fun arg(strings: StringManager, arg: String): String = when {
        !arg.startsWith(KEY_PREFIX) -> arg
        arg.startsWith(KEY_PREFIX + KEY_PREFIX) -> arg.substring(KEY_PREFIX.length)
        arg.length == KEY_PREFIX.length -> arg
        else -> strings.getString(arg.substring(KEY_PREFIX.length))
    }

    /** The text of [key] with [args] filled in, or of the plural form for [quantity]. */
    fun text(strings: StringManager, key: String, args: List<String>, quantity: Int? = null): String {
        val values = args.map { arg(strings, it) }
        return when {
            quantity != null -> strings.formatQuantity(key, quantity, values)
            values.isEmpty() -> strings.getString(key)
            else -> strings.format(key, values)
        }
    }
}
