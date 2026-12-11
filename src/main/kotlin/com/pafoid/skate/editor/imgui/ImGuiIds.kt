package com.pafoid.skate.editor.imgui

import com.pafoid.skate.engine.core.StringManager

object ImGuiIds {
    const val STABLE = "###"

    /** [text] shown, [id] hashed. */
    fun stable(text: String, id: String): String = "$text$STABLE$id"

    fun hashedPart(label: String): String {
        val i = label.lastIndexOf(STABLE)
        return if (i >= 0) label.substring(i) else label
    }
}

/** `"[prefix]<translation of key>###<key>"`: translated text with an ID that does not change with the language. */
fun StringManager.label(key: String, prefix: String = ""): String = ImGuiIds.stable(prefix + getString(key), key)
