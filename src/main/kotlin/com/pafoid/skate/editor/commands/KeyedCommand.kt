package com.pafoid.skate.editor.commands

/**
 * A command whose shown name depends on how it was created (one class, several actions), so it cannot use the per-class
 * `command.<CommandClass>` key.
 */
interface KeyedCommand {
    val displayNameKey: String
    val displayNameArgs: List<Any> get() = emptyList()
}
