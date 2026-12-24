package com.pafoid.skate.engine.scripting.api

import org.joml.Vector4f

/** Facade of an entity's text in the 3D world (name "WorldText"). A change shows on the next frame. */
interface ScriptWorldText {
    /** String-table key of the text, translated in the current language; empty shows [text] instead. */
    var key: String

    /** Values filling the key's placeholders, in order; an arg written `@some.key` is that key's text. */
    var args: List<String>

    /** Shown as is, and only while [key] is empty: a player's name, a number. `\n` starts a new line. */
    var text: String

    /** RGBA in [0, 1]; an alpha of 0 hides the text. Reads a copy, and the setter copies its argument. */
    var color: Vector4f
}
